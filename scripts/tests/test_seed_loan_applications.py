"""Standalone seed checks; opt in to rollback-only PostgreSQL with RUN_LOAN_POSTGRES_TESTS=1."""
import copy
import importlib.util
import json
import os
from pathlib import Path
from types import SimpleNamespace
import unittest
from unittest.mock import patch
import uuid

SPEC = importlib.util.spec_from_file_location(
    "loan_seed", Path(__file__).resolve().parents[1] / "seed_loan_applications.py")
SEED = importlib.util.module_from_spec(SPEC)
SPEC.loader.exec_module(SEED)
JAVA = os.environ.get("LOAN_TEST_JAVA", SEED.JAVA)
KEY = bytes(range(32))  # Public test-only key; never reads the seed key file.


def users():
    return [dict(id=9000 + i * 7, email=email, status="active")
            for i, email in enumerate(SEED.EMAILS)]


class LoanFixtureTests(unittest.TestCase):
    def test_two_stable_applications_per_actual_owner_id(self):
        accounts = users()
        expected = SEED.fixtures(accounts)
        self.assertEqual(400, len(expected))
        self.assertEqual(expected, SEED.fixtures(list(reversed(accounts))))
        for account in accounts:
            rows = [row for row, _ in expected.values() if row["owner_user_id"] == account["id"]]
            self.assertEqual(2, len(rows))
            self.assertEqual(1, sum(row["estimated_limit"] is None for row in rows))
        for public_id, (_, protected) in expected.items():
            self.assertEqual(5, uuid.UUID(public_id).version)
            self.assertTrue(protected[1]["national_id_placeholder"].startswith("TEST-RRN-"))

    def test_missing_duplicate_unexpected_or_inactive_accounts_rejected(self):
        for invalid in ([], users()[:-1], users() + [users()[0]],
                        users()[:-1] + [users()[0]],
                        [dict(users()[0], email="unexpected@example.test")] + users()[1:],
                        [dict(users()[0], status="inactive")] + users()[1:]):
            with self.subTest(size=len(invalid)), self.assertRaises(SEED.SeedError):
                SEED.fixtures(invalid)


class LoanCryptoTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.expected = SEED.fixtures(users())
        cls.public_id, (cls.row, cls.protected) = next(iter(cls.expected.items()))
        cls.plain = [json.dumps(value, ensure_ascii=False).encode() for value in cls.protected]
        cls.encrypted = SEED.crypto(KEY, [
            ("encrypt", cls.public_id, column, SEED.KEY_VERSION, value)
            for column, value in zip(SEED.COLUMNS, cls.plain)], JAVA)

    def test_three_json_fields_round_trip_with_distinct_random_nonces(self):
        decoded = SEED.crypto(KEY, [
            ("decrypt", self.public_id, column, SEED.KEY_VERSION, value)
            for column, value in zip(SEED.COLUMNS, self.encrypted)], JAVA)
        self.assertEqual(self.protected, [json.loads(value) for value in decoded])
        repeated = SEED.crypto(KEY, [
            ("encrypt", self.public_id, SEED.COLUMNS[0], SEED.KEY_VERSION, self.plain[0])
            for _ in range(2)], JAVA)
        self.assertEqual(5, len({value[1:13] for value in self.encrypted + repeated}))
        for plain, envelope in zip(self.plain, self.encrypted):
            self.assertEqual(1, envelope[0])
            self.assertEqual(len(plain) + 29, len(envelope))
            self.assertNotIn(plain, envelope)

    def test_wrong_key_aad_and_tampered_envelopes_rejected(self):
        envelope = self.encrypted[0]
        changes = {
            "key": (bytes(reversed(KEY)), self.public_id, SEED.COLUMNS[0], SEED.KEY_VERSION, envelope),
            "uuid": (KEY, str(uuid.uuid4()), SEED.COLUMNS[0], SEED.KEY_VERSION, envelope),
            "column": (KEY, self.public_id, SEED.COLUMNS[1], SEED.KEY_VERSION, envelope),
            "key_version": (KEY, self.public_id, SEED.COLUMNS[0], "local-seed-v2", envelope),
        }
        for name, offset in (("version", 0), ("nonce", 1), ("ciphertext", 13), ("tag", -1)):
            tampered = bytearray(envelope)
            tampered[offset] ^= 1
            changes[name] = (KEY, self.public_id, SEED.COLUMNS[0], SEED.KEY_VERSION, bytes(tampered))
        changes["truncated"] = (KEY, self.public_id, SEED.COLUMNS[0], SEED.KEY_VERSION, envelope[:28])
        for name, (key, public_id, column, version, value) in changes.items():
            with self.subTest(name=name), self.assertRaises(SEED.SeedError):
                SEED.crypto(key, [("decrypt", public_id, column, version, value)], JAVA)

    def snapshot(self):
        detail = dict(application_id=77, encryption_key_version=SEED.KEY_VERSION,
                      updated_at=self.row["updated_at"])
        detail.update({column: "\\x" + value.hex()
                       for column, value in zip(SEED.COLUMNS, self.encrypted)})
        return dict(users=users(), applications=[dict(self.row, id=77)], details=[detail])

    def test_validation_returns_missing_ids_and_does_not_mutate_snapshot(self):
        snapshot = self.snapshot()
        before = copy.deepcopy(snapshot)
        missing = SEED.validate(snapshot, self.expected, KEY, JAVA)
        self.assertEqual(sorted(set(self.expected) - {self.public_id}), missing)
        self.assertEqual(before, snapshot)
        with self.assertRaises(SEED.SeedError):
            SEED.validate(snapshot, self.expected, KEY, JAVA, complete=True)

    def test_seed_rejects_drift_missing_details_and_wrong_key_before_database_write(self):
        for defect in ("application", "missing_details", "protected", "wrong_key"):
            snapshot = self.snapshot()
            key = KEY
            if defect == "application":
                snapshot["applications"][0]["requested_amount"] += 1
            elif defect == "missing_details":
                snapshot["details"].clear()
            elif defect == "protected":
                snapshot["details"][0]["updated_at"] = "2000-01-01T00:00:00+00:00"
            else:
                key = bytes(reversed(KEY))
            before = copy.deepcopy(snapshot)
            with self.subTest(defect=defect), \
                    patch.object(SEED, "read_snapshot", return_value=snapshot), \
                    patch.object(SEED, "load_key", return_value=key), \
                    patch.object(SEED, "psql") as write, \
                    patch("sys.argv", ["seed_loan_applications.py", "seed", "--java", JAVA]):
                with self.assertRaises(SEED.SeedError):
                    SEED.main()
                write.assert_not_called()
                self.assertEqual(before, snapshot)


@unittest.skipUnless(os.environ.get("RUN_LOAN_POSTGRES_TESTS") == "1",
                     "Actual PostgreSQL rollback probes require explicit opt-in")
class LoanPostgresTests(unittest.TestCase):
    args = SimpleNamespace(container="zetty-policy-finance-postgres-1",
                           user="zetty_admin", database="zetty_backend")
    # Explicit negative IDs avoid advancing PostgreSQL's nontransactional identity sequences.
    application_id = -920000001
    second_id = -920000002
    public_id = "705da05a-aac4-408b-8565-37ea4069a9da"

    def fingerprint(self):
        return SEED.psql(self.args, """SELECT jsonb_build_array(
          (SELECT md5(string_agg(to_jsonb(u)::text, '' ORDER BY id)) FROM public.users u),
          (SELECT md5(string_agg(to_jsonb(a)::text, '' ORDER BY id)) FROM public.loan_applications a),
          (SELECT md5(string_agg(to_jsonb(d)::text, '' ORDER BY application_id)) FROM public.loan_protected_details d),
          (SELECT jsonb_agg(to_jsonb(s) ORDER BY sequencename) FROM pg_sequences s WHERE schemaname='public'));""")

    def run_rollback_probe(self, body):
        before = self.fingerprint()
        try:
            SEED.psql(self.args, "BEGIN; SET LOCAL lock_timeout='5s';" + body + "ROLLBACK;")
        finally:
            self.assertEqual(before, self.fingerprint(), "Rows and sequences must remain unchanged")

    def app_insert(self, identity=None, public_id=None, owner="(SELECT min(id) FROM public.users)"):
        return f"""INSERT INTO public.loan_applications
          (id,application_public_id,owner_user_id,application_status,annual_income,
           existing_loan_balance,requested_amount,estimated_limit,submitted_at,created_at,updated_at)
          OVERRIDING SYSTEM VALUE VALUES ({identity or self.application_id},
          '{public_id or self.public_id}',{owner},'SUBMITTED',0,0,1,NULL,now(),now(),now());"""

    @staticmethod
    def rejects(statement, condition):
        # PL/pgSQL EXCEPTION blocks create savepoints and undo each rejected statement.
        return f"""DO $$ BEGIN BEGIN {statement}
          RAISE EXCEPTION 'Expected constraint rejection did not occur';
          EXCEPTION WHEN {condition} THEN NULL; END; END $$;"""

    def test_foreign_keys_unique_ids_and_delete_restrict(self):
        details = f"""INSERT INTO public.loan_protected_details VALUES
          ({self.application_id},'\\x01','\\x02','\\x03','test-only',now());"""
        body = self.app_insert() + details
        body += self.rejects(self.app_insert(self.second_id), "unique_violation")
        body += self.rejects(details, "unique_violation")
        body += self.rejects(self.app_insert(self.second_id, str(uuid.uuid4()), "-920000099"),
                             "foreign_key_violation")
        body += self.rejects(details.replace(str(self.application_id), str(self.second_id)),
                             "foreign_key_violation")
        body += self.rejects(f"DELETE FROM public.loan_applications WHERE id={self.application_id};",
                             "foreign_key_violation")
        body += self.rejects("DELETE FROM public.users WHERE id=(SELECT min(id) FROM public.users);",
                             "foreign_key_violation")
        self.run_rollback_probe(body)

    def test_amount_bounds_and_null_estimated_limit(self):
        body = self.app_insert()
        for column, values in (("annual_income", (-1,)), ("existing_loan_balance", (-1,)),
                               ("requested_amount", (-1, 0)), ("estimated_limit", (-1,))):
            for value in values:
                body += self.rejects(f"UPDATE public.loan_applications SET {column}={value} "
                                     f"WHERE id={self.application_id};", "check_violation")
        body += f"UPDATE public.loan_applications SET estimated_limit=0 WHERE id={self.application_id};"
        body += f"UPDATE public.loan_applications SET estimated_limit=NULL WHERE id={self.application_id};"
        self.run_rollback_probe(body)

    def test_generated_cte_detail_failure_rolls_back_parent_and_prior_insert(self):
        account_id = int(SEED.psql(self.args, "SELECT min(id) FROM public.users;"))
        expected = SEED.fixtures([dict(user, id=account_id) for user in users()])
        fixture_id, (row, protected) = next(iter(expected.items()))
        row = dict(row, application_public_id=self.public_id)
        expected = {self.public_id: (row, protected)}
        generated = SEED.insert_sql(expected, [self.public_id], KEY, JAVA)
        # Supply an explicit identity solely to preserve the live DB sequence during the probe.
        generated = generated.replace("(application_public_id,", "(id,application_public_id,", 1)
        generated = generated.replace("VALUES (", f"OVERRIDING SYSTEM VALUE VALUES ({self.application_id},", 1)
        # Fail the child insert after its parent CTE has executed.
        generated = generated.replace("SELECT id,", "SELECT NULL::bigint,", 1)
        staged = self.app_insert(self.second_id, str(uuid.uuid4()))
        body = self.rejects(staged + generated, "not_null_violation")
        body += f"""DO $$ BEGIN IF EXISTS (SELECT 1 FROM public.loan_applications
          WHERE id IN ({self.application_id},{self.second_id})) THEN
          RAISE EXCEPTION 'Partial insert survived failure'; END IF; END $$;"""
        self.run_rollback_probe(body)


if __name__ == "__main__":
    unittest.main()
