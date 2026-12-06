import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.UUID;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

final class LoanSeedCrypto {
    private static final SecureRandom RANDOM = new SecureRandom();

    static byte[] transform(String operation, byte[] key, String publicId,
                            String column, String keyVersion, byte[] input)
            throws GeneralSecurityException {
        if (key.length != 32 || !UUID.fromString(publicId).toString().equals(publicId)
                || !Arrays.asList("basic_info_ciphertext", "identifier_ciphertext",
                        "eligibility_ciphertext").contains(column)
                || !keyVersion.matches("[a-zA-Z0-9_-]{1,50}")) {
            throw new IllegalArgumentException("Invalid crypto input");
        }
        boolean encrypt = operation.equals("encrypt");
        if (!encrypt && !operation.equals("decrypt")) {
            throw new IllegalArgumentException("Invalid crypto operation");
        }
        byte[] nonce = new byte[12];
        if (encrypt) {
            RANDOM.nextBytes(nonce);
        } else {
            if (input.length < 29 || input[0] != 1) {
                throw new IllegalArgumentException("Invalid envelope");
            }
            System.arraycopy(input, 1, nonce, 0, nonce.length);
        }
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(encrypt ? Cipher.ENCRYPT_MODE : Cipher.DECRYPT_MODE,
                new SecretKeySpec(key, "AES"), new GCMParameterSpec(128, nonce));
        cipher.updateAAD(("zetty-loan|v1|" + publicId + "|" + column + "|" + keyVersion)
                .getBytes(StandardCharsets.UTF_8));
        byte[] output = cipher.doFinal(encrypt ? input : Arrays.copyOfRange(input, 13, input.length));
        if (!encrypt) {
            return output;
        }
        byte[] envelope = new byte[13 + output.length];
        envelope[0] = 1;
        System.arraycopy(nonce, 0, envelope, 1, nonce.length);
        System.arraycopy(output, 0, envelope, 13, output.length);
        return envelope;
    }

    public static void main(String[] args) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            if (Runtime.version().feature() != 21 || args.length != 0) {
                throw new IllegalArgumentException("Java 21 and stdin input required");
            }
            byte[] key = Base64.getDecoder().decode(reader.readLine());
            String line;
            while ((line = reader.readLine()) != null) {
                String[] fields = line.split("\\t", -1);
                if (fields.length != 5) {
                    throw new IllegalArgumentException("Invalid input record");
                }
                byte[] output = transform(fields[0], key, fields[1], fields[2], fields[3],
                        Base64.getDecoder().decode(fields[4]));
                System.out.println(Base64.getEncoder().encodeToString(output));
            }
            Arrays.fill(key, (byte) 0);
        } catch (java.io.IOException | GeneralSecurityException | IllegalArgumentException e) {
            System.err.println("Loan seed crypto failed; no input values displayed.");
            System.exit(1);
        }
    }
}
