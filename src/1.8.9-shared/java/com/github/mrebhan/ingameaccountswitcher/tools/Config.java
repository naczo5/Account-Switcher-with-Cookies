package com.github.mrebhan.ingameaccountswitcher.tools;

import com.github.mrebhan.ingameaccountswitcher.tools.alt.AccountData;
import com.github.mrebhan.ingameaccountswitcher.tools.alt.AltDatabase;
import the_fireplace.iasencrypt.Standards;

import java.io.*;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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

	private static Config instance = null;

	private static final String configFileName = Standards.cfgn;

	/**
	 * Per-process suffix for the temp file: the Forge and the Ornithe build
	 * share this folder, and two clients saving at once must never write the
	 * same temp file. Stable per process, so no orphaned temps accumulate.
	 */
	private static final String TMP_SUFFIX = ".tmp" + java.lang.management.ManagementFactory.getRuntimeMXBean().getName().split("@")[0];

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
		// Read first: getKey loads a config that was not read yet.
		this.getKey(key.getValue1());
		// One critical section with the snapshot in saveToFile(), so a save on
		// another thread never sees the key removed but not yet re-added.
		// removeKey drops every entry with this key, so the old null check was
		// redundant.
		synchronized (field_218893_c) {
			this.removeKey(key.getValue1());
			field_218893_c.add(key);
		}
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
		// The pre-1.0 user.cfg is not merged here: its records hold plain
		// credentials, so they have to go through the credential conversion in
		// Standards, which also deletes the file once the converted accounts are on
		// disk. Merging them verbatim into the encrypted database, as this method
		// used to, left plain records the account selector could not decrypt.
		readFromFile();
	}

	private static File configFile() {
		return new File(Standards.IASFOLDER, configFileName);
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

	/**
	 * Writes the account database to a file next to it and only moves that file
	 * over the database once it is complete, so a failed write or a crash leaves
	 * the stored accounts intact instead of truncated.
	 *
	 * @return whether the database file was replaced
	 */
	private static boolean saveToFile() {
		File file = configFile();
		File temp = new File(file.getPath() + TMP_SUFFIX);
		byte[] data = serializeSnapshot();
		if (data == null)
			return false;
		try {
			OutputStream out = new FileOutputStream(temp);
			try {
				out.write(data);
				out.flush();
			} finally {
				out.close();
			}
		} catch (IOException e) {
			e.printStackTrace();
			remove(temp);
			return false;
		}
		// renameTo refuses to replace a hidden file on Windows, so the old database
		// is unhidden for the move and the replaced one is hidden again afterwards.
		setHidden(temp, true);
		setHidden(file, false);
		boolean moved = move(temp, file);
		if (!moved)
			remove(temp);
		setHidden(file, true);
		if (!moved)
			return false;
		knownDiskStamp = stampOf(file);
		return true;
	}

	/**
	 * Serializes this database into memory while holding the monitors the merge in
	 * {@link #mergeFrom(Config)} takes, so the walk cannot race an edit of the pair
	 * list or of the live account list on the client thread. The bytes reach the
	 * disk afterwards, outside those monitors, so a slow disk does not stall the
	 * client thread either.
	 *
	 * @return the stored form of this database, or {@code null} when it cannot be
	 *         serialized
	 */
	private static byte[] serializeSnapshot() {
		Config current = instance;
		if (current == null || current.field_218893_c == null)
			return null;
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		try {
			ObjectOutputStream out = new ObjectOutputStream(buffer);
			try {
				// Pairs first, then the account list: the merge takes the same two
				// monitors in that order, and an ArrayList cannot be walked while the
				// client thread removes or adds a row.
				synchronized (current.field_218893_c) {
					int index = indexOfKey(current.field_218893_c, "altaccounts");
					Object accounts = index < 0 ? null : current.field_218893_c.get(index).getValue2();
					ArrayList<AccountData> alts = accounts instanceof AltDatabase ? ((AltDatabase) accounts).getAlts() : null;
					if (alts == null) {
						out.writeObject(current);
					} else {
						synchronized (alts) {
							out.writeObject(current);
						}
					}
				}
			} finally {
				out.close();
			}
		} catch (IOException e) {
			System.err.println("IAS: Could not serialize the account database, keeping the stored version");
			e.printStackTrace();
			return null;
		}
		return buffer.toByteArray();
	}

	/**
	 * Replaces {@code to} with {@code from}. {@link Files#move} swaps the file in
	 * one step on both platforms; {@link File#renameTo} is only a fallback, as it
	 * refuses to replace an existing file on Windows.
	 */
	private static boolean move(File from, File to) {
		try {
			Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING);
			return true;
		} catch (Exception e) {
			// Recoverable: the renameTo fallback below usually succeeds; keep the log quiet.
			System.err.println("IAS: Could not replace " + to + " with " + from + ", trying renameTo");
		}
		if (from.renameTo(to))
			return true;
		System.err.println("IAS: Could not write " + to + ", keeping the stored accounts");
		return false;
	}

	private static void remove(File file) {
		if (file.exists() && !file.delete())
			System.err.println("IAS: Could not delete " + file);
	}

	/**
	 * Sets or clears the hidden attribute, which the account files carry on
	 * Windows. Missing files and file systems without DOS attributes are ignored.
	 */
	private static void setHidden(File file, boolean hidden) {
		try {
			Path path = file.toPath();
			DosFileAttributes attr = Files.readAttributes(path, DosFileAttributes.class);
			if (attr.isHidden() == hidden)
				return;
			DosFileAttributeView view = Files.getFileAttributeView(path, DosFileAttributeView.class);
			if (view != null)
				view.setHidden(hidden);
		} catch (NoSuchFileException e) {
			// Nothing to mark yet.
		} catch (Exception e) {
			e.printStackTrace();
		}
	}
}
