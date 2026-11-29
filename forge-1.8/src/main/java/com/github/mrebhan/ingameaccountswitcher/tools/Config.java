package com.github.mrebhan.ingameaccountswitcher.tools;

import com.github.mrebhan.ingameaccountswitcher.tools.alt.AccountData;
import com.github.mrebhan.ingameaccountswitcher.tools.alt.AltDatabase;
import net.minecraft.client.Minecraft;
import the_fireplace.iasencrypt.Standards;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.DosFileAttributeView;
import java.nio.file.attribute.DosFileAttributes;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
/**
 * @author mrebhan
 * @author The_Fireplace
 */
public class Config implements Serializable {
	public static final long serialVersionUID = 0xDEADBEEF;

	private static final char[] HEX = "0123456789abcdef".toCharArray();

	private static final String legacyFileName = "user.cfg";

	private static Config instance = null;

	private static final String configFileName = Standards.cfgn;

	/**
	 * Fingerprint of the account database file as this process last read or
	 * wrote it. The Forge and the Ornithe build share one user-wide file, so a
	 * different fingerprint means another client changed it in the meantime.
	 */
	private static String knownDiskStamp = null;

	private ArrayList<Pair<String, Object>> field_218893_c;

	public static Config getInstance() {
		return instance;
	}

	private Config() {
		this.field_218893_c = new ArrayList<Pair<String, Object>>();
		instance = this;
	}

	public void setKey(Pair<String, Object> key) {
		if (this.getKey(key.getValue1()) != null)
			this.removeKey(key.getValue1());
		field_218893_c.add(key);
		save();
	}

	public void setKey(String key, Object value) {
		this.setKey(new Pair<String, Object>(key, value));
	}

	public Object getKey(String key) {
		if(field_218893_c == null){
			System.out.println("Error: Config failed to load during PreInitialization. Loading now.");
			load();
		}
		synchronized (field_218893_c) {
			for (Pair<String, Object> aField_218893_c : field_218893_c) {
				if (aField_218893_c.getValue1().equals(key))
					return aField_218893_c.getValue2();
			}
		}

		return null;
	}

	private void removeKey(String key) {
		for (int i = 0; i < field_218893_c.size(); i++) {
			if (field_218893_c.get(i).getValue1().equals(key))
				field_218893_c.remove(i);
		}
	}

	public static synchronized boolean save() {
		mergeExternalChanges();
		return saveToFile();
	}

	public static synchronized void load() {
		Config legacy = loadFromOld();
		readFromFile();
		if (legacy == null)
			return;
		boolean merged = instance.mergeFrom(legacy);
		if (merged && !save()) {
			System.err.println("IAS: Could not write " + configFile() + ", keeping " + legacyFile());
			return;
		}
		File migrated = legacyFile();
		if (migrated.exists() && !migrated.delete())
			System.err.println("IAS: Could not delete the migrated " + migrated);
	}

	private static File configFile() {
		return new File(Standards.IASFOLDER, configFileName);
	}

	private static File legacyFile() {
		return new File(Minecraft.getMinecraft().mcDataDir, legacyFileName);
	}

	/**
	 * Another client may have added accounts to the shared database since this
	 * process last read or wrote it. Merging that state in before writing keeps
	 * those accounts instead of replacing them with this process's older
	 * snapshot. Local values win; only entries this process is missing are
	 * adopted.
	 */
	private static void mergeExternalChanges() {
		if (instance == null)
			return;
		File file = configFile();
		if (!file.isFile())
			return;
		String stamp = stampOf(file);
		if (stamp == null || stamp.equals(knownDiskStamp))
			return;
		Config onDisk = readConfig(file);
		if (onDisk == null || onDisk == instance)
			return;
		if (instance.mergeFrom(onDisk))
			System.err.println("IAS: Merged the accounts another client wrote to " + file);
	}

	/**
	 * Adds every entry of {@code other} that this instance does not have yet.
	 * Values this instance already holds are never replaced, so local edits are
	 * not reverted; accounts are merged entry by entry.
	 *
	 * @return whether anything was added
	 */
	private boolean mergeFrom(Config other) {
		if (other == null || other.field_218893_c == null)
			return false;
		if (this.field_218893_c == null)
			this.field_218893_c = new ArrayList<Pair<String, Object>>();
		boolean merged = false;
		// Workers (profile manager) can save off-thread while the client thread
		// reads; every mutation and read of the pairs and the account list is
		// therefore under the list's own monitor.
		synchronized (this.field_218893_c) {
			for (Pair<String, Object> external : other.field_218893_c) {
				if (external == null || external.getValue1() == null)
					continue;
				int index = indexOfKey(this.field_218893_c, external.getValue1());
				if (index < 0) {
					this.field_218893_c.add(external);
					merged = true;
					continue;
				}
				Object localValue = this.field_218893_c.get(index).getValue2();
				Object externalValue = external.getValue2();
				if (localValue == null) {
					this.field_218893_c.set(index, external);
					merged = true;
				} else if (localValue instanceof AltDatabase && externalValue instanceof AltDatabase) {
					merged |= mergeAlts((AltDatabase) localValue, (AltDatabase) externalValue);
				}
			}
		}
		return merged;
	}

	private static int indexOfKey(List<Pair<String, Object>> pairs, String key) {
		for (int i = 0; i < pairs.size(); i++) {
			Pair<String, Object> pair = pairs.get(i);
			if (pair != null && key.equals(pair.getValue1()))
				return i;
		}
		return -1;
	}

	private static boolean mergeAlts(AltDatabase local, AltDatabase external) {
		ArrayList<AccountData> localAlts = local.getAlts();
		ArrayList<AccountData> externalAlts = external.getAlts();
		if (localAlts == null || externalAlts == null)
			return false;
		boolean merged = false;
		// The live list the client thread iterates; the lock pairs with the
		// synchronized readers in GuiAccountSelector.
		synchronized (localAlts) {
			for (AccountData data : new ArrayList<AccountData>(externalAlts)) {
				if (data == null || containsAlt(localAlts, data))
					continue;
				localAlts.add(data);
				merged = true;
			}
		}
		return merged;
	}

	private static boolean containsAlt(List<AccountData> alts, AccountData data) {
		for (AccountData local : alts) {
			if (local == null)
				continue;
			// The same identity Standards.hasData dedupes migrated accounts by; the user
			// fallback also catches a plain and an extended entry of one account.
			if (local.equalsBasic(data) || (local.user != null && local.user.equals(data.user)))
				return true;
		}
		return false;
	}

	/**
	 * Fingerprint of the account database file, or {@code null} when there is no
	 * such file. The content is hashed instead of using the length and the
	 * timestamp, because two clients can write the same size within the
	 * timestamp granularity of the file system.
	 */
	private static String stampOf(File file) {
		if (!file.isFile())
			return null;
		try {
			MessageDigest digest = MessageDigest.getInstance("SHA-256");
			InputStream in = new FileInputStream(file);
			try {
				byte[] buffer = new byte[4096];
				int read;
				while ((read = in.read(buffer)) > 0)
					digest.update(buffer, 0, read);
			} finally {
				in.close();
			}
			byte[] hash = digest.digest();
			StringBuilder stamp = new StringBuilder(hash.length * 2);
			for (byte b : hash)
				stamp.append(HEX[(b >> 4) & 0xF]).append(HEX[b & 0xF]);
			return stamp.toString();
		} catch (Exception e) {
			return file.length() + ":" + file.lastModified();
		}
	}

	private static void readFromFile() {
		File f = configFile();
		// Taken before the read: if another client writes while we load, the stamp is
		// older than the content we hold, so the next save merges instead of overwriting.
		String stamp = stampOf(f);
		if (f.exists()) {
			try {
				ObjectInputStream stream = new ObjectInputStream(new FileInputStream(f));
				try {
					instance = (Config) stream.readObject();
				} finally {
					// Closed before the recovery below, or the file cannot be renamed on Windows.
					stream.close();
				}
			} catch (IOException | ClassNotFoundException e) {
				e.printStackTrace();
				instance = new Config();
				preserveUnreadable(f);
			}
		}
		if (instance == null)
			instance = new Config();
		knownDiskStamp = f.isFile() ? stamp : null;
	}

	/**
	 * Keeps a database this process cannot deserialize, so the accounts in it
	 * survive for a manual recovery. The file is renamed out of the way of
	 * {@link #configFile()}, which leaves the path free for the next save and
	 * keeps the unreadable content untouched next to it. When the rename fails
	 * the file is left where it is: still recoverable, and never deleted.
	 */
	private static void preserveUnreadable(File file) {
		File backup = new File(file.getPath() + ".bak");
		// renameTo refuses to replace on Windows; clear a stale backup so a
		// repeat corruption still gets moved aside (keeping the newest unreadable copy).
		if (backup.exists() && !backup.delete())
			backup = null;
		if (backup != null && file.renameTo(backup)) {
			System.err.println("IAS: Could not read " + file + ", kept it as " + backup);
			return;
		}
		System.err.println("IAS: Could not read " + file + " and could not move it aside, leaving it in place");
	}

	/**
	 * Reads the account database without touching {@link #instance}.
	 *
	 * @return the stored database, or {@code null} when it cannot be read
	 */
	private static Config readConfig(File f) {
		try {
			ObjectInputStream stream = new ObjectInputStream(new FileInputStream(f));
			try {
				return (Config) stream.readObject();
			} finally {
				stream.close();
			}
		} catch (Exception e) {
			System.err.println("IAS: Could not read " + f + ", saving this client's accounts only");
			e.printStackTrace();
			return null;
		}
	}

	private static boolean saveToFile() {
		File file = configFile();
		try{
			Path path = file.toPath();
			DosFileAttributes attr = Files.readAttributes(path, DosFileAttributes.class);
			DosFileAttributeView view = Files.getFileAttributeView(path, DosFileAttributeView.class);
			if(attr.isHidden())
				view.setHidden(false);
		}catch(NoSuchFileException e) {

		}catch(Exception e){
			e.printStackTrace();
		}
		boolean written;
		try {
			ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(file));
			out.writeObject(instance);
			out.close();
			written = true;
		} catch (IOException e) {
			e.printStackTrace();
			written = false;
		}
		if (written)
			knownDiskStamp = stampOf(file);
		try{
			Path path = file.toPath();
			DosFileAttributes attr = Files.readAttributes(path, DosFileAttributes.class);
			DosFileAttributeView view = Files.getFileAttributeView(path, DosFileAttributeView.class);
			if(!attr.isHidden())
				view.setHidden(true);
		}catch(Exception e){
			e.printStackTrace();
		}
		return written;
	}

	/**
	 * Reads the pre-1.0 account file without deleting it. The caller only removes
	 * it once the converted accounts are in the database on disk, so a crash
	 * during startup cannot lose them.
	 */
	private static Config loadFromOld(){
		File f = legacyFile();
		if (f.exists()) {
			try {
				ObjectInputStream stream = new ObjectInputStream(new FileInputStream(f));
				Config legacy = (Config) stream.readObject();
				stream.close();
				System.out.println("Loaded data from old file");
				return legacy;
			} catch (IOException e) {
				e.printStackTrace();
			} catch (ClassNotFoundException e) {
				e.printStackTrace();
			}
		}
		return null;
	}
}
