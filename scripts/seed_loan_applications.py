#!/usr/bin/env python3
"""Local synthetic loan fixtures. Normal commands print counts, never protected values."""
import argparse
import base64
import datetime as dt
import json
import os
from pathlib import Path
import secrets
import stat
import subprocess
import sys
import uuid

ROOT = Path(__file__).resolve().parents[1]
KEY_FILE = ROOT / ".env.seed-loans.local"
KEY_VERSION = "local-seed-v1"
COLUMNS = ("basic_info_ciphertext", "identifier_ciphertext", "eligibility_ciphertext")
NAMESPACE = uuid.UUID("90931c60-8309-5aca-b269-27c7f7771e08")
EMAILS = [f"seed{i:04d}@example.test" for i in range(1, 201)]
JAVA = os.environ.get("JAVA_HOME", "")
JAVA = str(Path(JAVA) / "bin/java") if JAVA else "java"


class SeedError(Exception):
    pass


def literal(value):
    return "'" + str(value).replace("'", "''") + "'"


def psql(args, sql):
    command = ["docker", "exec", "-i", args.container, "psql", "-X", "-qAt",
               "-v", "ON_ERROR_STOP=1", "-U", args.user, "-d", args.database]
    result = subprocess.run(command, input="SET timezone='UTC'; SET client_min_messages=warning;\n" + sql,
                            text=True, capture_output=True, timeout=90)
    if result.returncode:
        # PostgreSQL errors can quote rejected row contents.
        raise SeedError("Database command failed; transaction rolled back. Check schema, connection or concurrent changes.")
    return result.stdout.strip()


def loan_ddl():
    return (ROOT / "db/ddl/schema.sql").read_text().split(
        "-- Loan application schema (local synthetic data).", 1)[1]


def expected_schema():
    ddl = loan_ddl().replace("IF NOT EXISTS ", "")
    ddl = ddl.replace("CREATE TABLE public.", "CREATE TEMP TABLE ")
    ddl = ddl.replace("public.loan_applications", "pg_temp.loan_applications")
    ddl = ddl.replace("public.loan_protected_details", "pg_temp.loan_protected_details")
    ddl = ddl.replace("public.users", "pg_temp.users")
    return "CREATE TEMP TABLE users (id BIGINT PRIMARY KEY);" + ddl + """
CREATE FUNCTION pg_temp.loan_shape(target regclass) RETURNS jsonb LANGUAGE sql AS $$
 SELECT jsonb_build_object(
 'columns', (SELECT jsonb_agg(jsonb_build_array(a.attname, format_type(a.atttypid,a.atttypmod),
   a.attnotnull,a.attidentity,pg_get_expr(d.adbin,d.adrelid)) ORDER BY a.attnum)
   FROM pg_attribute a LEFT JOIN pg_attrdef d ON d.adrelid=a.attrelid AND d.adnum=a.attnum
   WHERE a.attrelid=target AND a.attnum>0 AND NOT a.attisdropped),
 'constraints', (SELECT jsonb_agg(value ORDER BY value) FROM
   (SELECT jsonb_build_array(contype,replace(replace(pg_get_constraintdef(oid),
      'public.',''),'pg_temp.',''),convalidated,condeferrable,condeferred) value
    FROM pg_constraint WHERE conrelid=target) c),
 'indexes', (SELECT jsonb_agg(value ORDER BY value) FROM
   (SELECT jsonb_build_array(i.indisunique,i.indisprimary,i.indisvalid,i.indisready,
     am.amname,i.indoption::text,i.indclass::text,i.indcollation::text,
     (SELECT jsonb_agg(pg_get_indexdef(i.indexrelid,n,true) ORDER BY n)
      FROM generate_series(1,i.indnatts) n),
     pg_get_expr(i.indpred,i.indrelid)) value
    FROM pg_index i JOIN pg_class c ON c.oid=i.indexrelid JOIN pg_am am ON am.oid=c.relam
    WHERE i.indrelid=target) ix),
 'table', (SELECT jsonb_build_array(relkind,relrowsecurity) FROM pg_class WHERE oid=target));
$$;
"""


def guard_schema(required=True):
    return "\n".join(f"""
DO $$ BEGIN
 IF to_regclass('public.{table}') IS NULL THEN
   {"RAISE EXCEPTION 'Required loan table missing';" if required else "NULL;"}
 ELSIF pg_temp.loan_shape('public.{table}'::regclass)
       IS DISTINCT FROM pg_temp.loan_shape('pg_temp.{table}'::regclass) THEN
   RAISE EXCEPTION 'Loan schema drift';
 END IF;
END $$;
""" for table in ("loan_applications", "loan_protected_details"))


def snapshot_sql():
    emails = ",".join(map(literal, EMAILS))
    return f"""SELECT jsonb_build_object(
 'users', (SELECT coalesce(jsonb_agg(to_jsonb(u) ORDER BY u.email),'[]'::jsonb)
   FROM (SELECT id,user_public_id,email,status FROM public.users WHERE email IN ({emails})) u),
 'applications', (SELECT coalesce(jsonb_agg(to_jsonb(a) ORDER BY a.id),'[]'::jsonb)
   FROM public.loan_applications a),
 'details', (SELECT coalesce(jsonb_agg(to_jsonb(d) ORDER BY d.application_id),'[]'::jsonb)
   FROM public.loan_protected_details d))"""


def read_snapshot(args):
    sql = "BEGIN;" + expected_schema() + guard_schema() + snapshot_sql() + ";ROLLBACK;"
    return json.loads(psql(args, sql))


def load_key(create, has_data):
    if not KEY_FILE.exists():
        if has_data or not create:
            raise SeedError("Local key missing; existing protected data must retain its original key.")
        try:
            fd = os.open(KEY_FILE, os.O_WRONLY | os.O_CREAT | os.O_EXCL, 0o600)
        except FileExistsError:
            raise SeedError("Key appeared concurrently; rerun with the existing key.") from None
        with os.fdopen(fd, "w") as stream:
            stream.write("LOAN_SEED_KEY_BASE64=" + base64.b64encode(secrets.token_bytes(32)).decode() + "\n")
            stream.flush()
            os.fsync(stream.fileno())
    fd = os.open(KEY_FILE, os.O_RDONLY | os.O_NOFOLLOW)
    with os.fdopen(fd) as stream:
        info = os.fstat(stream.fileno())
        if not stat.S_ISREG(info.st_mode) or stat.S_IMODE(info.st_mode) != 0o600 or info.st_uid != os.getuid():
            raise SeedError("Local key must be an owner-only regular file with mode 0600.")
        content = stream.read(256).strip()
    prefix = "LOAN_SEED_KEY_BASE64="
    if not content.startswith(prefix):
        raise SeedError("Invalid local key file.")
    key = base64.b64decode(content[len(prefix):], validate=True)
    if len(key) != 32:
        raise SeedError("Local key must contain exactly 32 bytes.")
    return key


def crypto(key, records, java=JAVA):
    if not records:
        return []
    payload = base64.b64encode(key).decode() + "\n"
    payload += "".join("\t".join((op, public_id, column, version, base64.b64encode(data).decode())) + "\n"
                       for op, public_id, column, version, data in records)
    result = subprocess.run([java, str(ROOT / "scripts/LoanSeedCrypto.java")], input=payload,
                            capture_output=True, text=True, timeout=90)
    if result.returncode:
        raise SeedError("Crypto failed: check Java 21, original key, envelope and AAD integrity.")
    values = [base64.b64decode(line, validate=True) for line in result.stdout.splitlines()]
    if len(values) != len(records):
        raise SeedError("Crypto result count mismatch.")
    return values


def fixtures(users):
    if len(users) != 200 or {u["email"] for u in users} != set(EMAILS) or any(u["status"] != "active" for u in users):
        raise SeedError("Exactly 200 expected active seed accounts are required.")
    result = {}
    for user in users:
        number = int(user["email"][4:8])
        for ordinal in (1, 2):
            public_id = str(uuid.uuid5(NAMESPACE, f"zetty-loan-seed-v1|{user['email']}|{ordinal}"))
            timestamp = (dt.datetime(2026, 1, 1, tzinfo=dt.timezone.utc)
                         + dt.timedelta(hours=number * 2 + ordinal)).isoformat()
            row = dict(application_public_id=public_id, owner_user_id=user["id"],
                       application_status="SUBMITTED", annual_income=30_000_000 + number * 100_000,
                       existing_loan_balance=number % 10 * 1_000_000,
                       requested_amount=100_000_000 + number % 20 * 5_000_000,
                       estimated_limit=None if ordinal == 1 else 120_000_000 + number % 10 * 5_000_000,
                       submitted_at=timestamp, created_at=timestamp, updated_at=timestamp)
            protected = [dict(name=f"합성신청인-{number:04d}", phone=f"TEST-PHONE-{number:04d}",
                              address=f"가상시 합성구 테스트로 {number} 모의주택 {ordinal}호"),
                         dict(national_id_placeholder=f"TEST-RRN-{number:04d}"),
                         dict(disability=number % 4 == 0,
                              confirmation_status="MOCK_CONFIRMED" if ordinal == 2 else "MOCK_PENDING")]
            result[public_id] = (row, protected)
    return result


def validate(snapshot, expected, key, java, complete=False):
    apps = {a["id"]: a for a in snapshot["applications"]}
    details = {d["application_id"]: d for d in snapshot["details"]}
    records = []
    for detail in snapshot["details"]:
        app = apps.get(detail["application_id"])
        if app is None or detail["encryption_key_version"] != KEY_VERSION:
            raise SeedError("Protected data ownership or key version mismatch.")
        records.extend(("decrypt", app["application_public_id"], col, KEY_VERSION,
                        bytes.fromhex(detail[col][2:])) for col in COLUMNS)
    decoded = iter(crypto(key, records, java))
    plaintext = {d["application_id"]: [json.loads(next(decoded)) for _ in COLUMNS]
                 for d in snapshot["details"]}
    owners = {u["id"] for u in snapshot["users"]}
    existing = set()
    for app in apps.values():
        public_id = app["application_public_id"]
        if public_id not in expected:
            if app["owner_user_id"] in owners:
                raise SeedError("Unexpected application already belongs to a seed account.")
            continue
        wanted, protected = expected[public_id]
        if {k: v for k, v in app.items() if k != "id"} != wanted:
            raise SeedError("Existing application content differs; no rows changed.")
        detail = details.get(app["id"])
        if detail is None or detail["updated_at"] != wanted["updated_at"] or plaintext[app["id"]] != protected:
            raise SeedError("Existing protected content differs or is missing; no rows changed.")
        existing.add(public_id)
    missing = set(expected) - existing
    if complete and missing:
        raise SeedError("Seed dataset is incomplete.")
    return sorted(missing)


def insert_sql(expected, missing, key, java):
    records = [("encrypt", public_id, column, KEY_VERSION,
                json.dumps(value, ensure_ascii=False, sort_keys=True).encode())
               for public_id in missing for column, value in zip(COLUMNS, expected[public_id][1])]
    encrypted = iter(crypto(key, records, java))
    statements = []
    for public_id in missing:
        row = expected[public_id][0]
        values = ["NULL" if value is None else literal(value) for value in row.values()]
        ciphertext = ["decode(" + literal(next(encrypted).hex()) + ",'hex')" for _ in COLUMNS]
        statements.append(f"""WITH inserted AS (
 INSERT INTO public.loan_applications ({','.join(row)}) VALUES ({','.join(values)}) RETURNING id)
 INSERT INTO public.loan_protected_details
 (application_id,{','.join(COLUMNS)},encryption_key_version,updated_at)
 SELECT id,{','.join(ciphertext)},{literal(KEY_VERSION)},{literal(row['updated_at'])}::timestamptz FROM inserted;""")
    return "\n".join(statements)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("command", choices=("schema", "seed", "verify", "sample"))
    parser.add_argument("--container", default="zetty-policy-finance-postgres-1")
    parser.add_argument("--database", default="zetty_backend")
    parser.add_argument("--user", default="zetty_admin")
    parser.add_argument("--java", default=JAVA, help="Java 21 executable (or set JAVA_HOME)")
    args = parser.parse_args()
    if args.command == "schema":
        psql(args, "BEGIN; SET LOCAL lock_timeout='5s'; SELECT pg_advisory_xact_lock(86420001);"
             + expected_schema() + guard_schema(False) + loan_ddl() + guard_schema() + "COMMIT;")
        print("schema_verified_tables=2")
        return
    snapshot = read_snapshot(args)
    expected = fixtures(snapshot["users"])
    key = load_key(args.command == "seed", bool(snapshot["details"]))
    missing = validate(snapshot, expected, key, args.java, complete=args.command != "seed")
    if args.command == "seed":
        inserts = insert_sql(expected, missing, key, args.java)
        before = literal(json.dumps(snapshot)) + "::jsonb"
        sql = ("BEGIN; SET LOCAL lock_timeout='5s'; SELECT pg_advisory_xact_lock(86420001);"
               "LOCK TABLE public.users IN SHARE MODE;"
               "LOCK TABLE public.loan_applications, public.loan_protected_details IN SHARE ROW EXCLUSIVE MODE;"
               + expected_schema() + guard_schema()
               + f"SELECT 1 / CASE WHEN ({snapshot_sql()}) IS NOT DISTINCT FROM {before} THEN 1 ELSE 0 END;"
               + inserts + "COMMIT;")
        psql(args, sql)
        print(f"users=200 applications=400 protected_details=400 inserted={len(missing)} unchanged={400-len(missing)}")
    elif args.command == "verify":
        print("users=200 applications=400 protected_details=400 decrypted_fields=1200")
    else:
        app = next(a for a in snapshot["applications"] if a["application_public_id"] == sorted(expected)[0])
        detail = next(d for d in snapshot["details"] if d["application_id"] == app["id"])
        decrypted = crypto(key, [("decrypt", app["application_public_id"], col, KEY_VERSION,
                                 bytes.fromhex(detail[col][2:])) for col in COLUMNS], args.java)
        print(json.dumps(dict(application=app, protected=dict(zip(COLUMNS,
                         [json.loads(value) for value in decrypted]))), ensure_ascii=False, indent=2))


if __name__ == "__main__":
    try:
        main()
    except (SeedError, OSError, ValueError, subprocess.TimeoutExpired) as error:
        message = str(error) if isinstance(error, SeedError) else "Local seed command failed; input values omitted."
        print(message, file=sys.stderr)
        sys.exit(1)
