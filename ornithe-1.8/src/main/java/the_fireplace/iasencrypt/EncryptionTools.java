package the_fireplace.iasencrypt;

import javax.crypto.*;
import javax.crypto.spec.SecretKeySpec;
import java.io.UnsupportedEncodingException;
import java.security.InvalidKeyException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Base64;

/**
 * @author The_Fireplace
 * @author BrainStone
 */
public final class EncryptionTools {
	public static final String DEFAULT_ENCODING = "UTF-8";
	/**
	 * MIME Base64: 76 columns, line-wrapped. This is the same alphabet, padding
	 * and wrapping as {@code sun.misc.BASE64Encoder}, which is gone on Java 9+
	 * and therefore unavailable on the Java 25 runtime OneClient uses. Both
	 * {@code sun.misc.BASE64Decoder} and this MIME decoder skip line breaks, so
	 * existing {@code forge-1.8} account files stay readable in both directions.
	 */
	private static final Base64.Encoder enc = Base64.getMimeEncoder();
	private static final Base64.Decoder dec = Base64.getMimeDecoder();
	/**
	 * Neither {@link MessageDigest} nor {@link KeyGenerator} is thread-safe, and
	 * the GUI thread decrypts an account while a background worker encrypts
	 * refreshed credentials. A shared instance can therefore derive the wrong AES
	 * key, so every thread gets its own digest and every key generation uses a
	 * fresh generator.
	 */
	private static final ThreadLocal<MessageDigest> sha512 = new ThreadLocal<MessageDigest>() {
		@Override
		protected MessageDigest initialValue() {
			return getSha512Hasher();
		}
	};
	private static final String secretSalt = "${secretSalt}";

	public static String decodeOld(String text) {
		try {
			return new String(dec.decode(text), DEFAULT_ENCODING);
		} catch (UnsupportedEncodingException | IllegalArgumentException e) {
			return null;
		}
	}

	public static String encode(String text) {
		try {
			byte[] data = text.getBytes(DEFAULT_ENCODING);
			Cipher cipher = Cipher.getInstance("AES");
			cipher.init(Cipher.ENCRYPT_MODE, getSecretKey());

			return enc.encodeToString(cipher.doFinal(data));
		} catch (BadPaddingException e) {
			throw new RuntimeException("The password does not match", e);
		} catch (IllegalArgumentException | IllegalBlockSizeException | InvalidKeyException
				| UnsupportedEncodingException | NoSuchAlgorithmException | NoSuchPaddingException e) {
			throw new RuntimeException(e);
		}
	}

	public static String decode(String text) {
		try {
			byte[] data = dec.decode(text);
			Cipher cipher = Cipher.getInstance("AES");
			cipher.init(Cipher.DECRYPT_MODE, getSecretKey());

			return new String(cipher.doFinal(data), DEFAULT_ENCODING);
		} catch (BadPaddingException e) {
			throw new RuntimeException("The password does not match", e);
		} catch (IllegalArgumentException | IllegalBlockSizeException | InvalidKeyException
				| UnsupportedEncodingException | NoSuchAlgorithmException | NoSuchPaddingException e) {
			throw new RuntimeException(e);
		}
	}

	public static String generatePassword() {
		KeyGenerator keyGen = getAESGenerator();
		keyGen.init(256);
		return enc.encodeToString(keyGen.generateKey().getEncoded());
	}

	private static MessageDigest getSha512Hasher() {
		try {
			return MessageDigest.getInstance("SHA-512");
		} catch (NoSuchAlgorithmException e) {
			throw new RuntimeException(e);
		}
	}

	private static KeyGenerator getAESGenerator() {
		try {
			return KeyGenerator.getInstance("AES");
		} catch (NoSuchAlgorithmException e) {
			throw new RuntimeException(e);
		}
	}

	private static SecretKeySpec getSecretKey() {
		try {
			String password = secretSalt + Standards.getPassword() + secretSalt;
			byte[] key = Arrays.copyOf(sha512.get().digest(password.getBytes(DEFAULT_ENCODING)), 16);

			return new SecretKeySpec(key, "AES");
		} catch (UnsupportedEncodingException e) {
			throw new RuntimeException(e);
		}
	}
}
