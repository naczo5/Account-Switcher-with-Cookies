package the_fireplace.iasencrypt;

import com.github.mrebhan.ingameaccountswitcher.tools.Config;
import com.github.mrebhan.ingameaccountswitcher.tools.alt.AccountData;
import com.github.mrebhan.ingameaccountswitcher.tools.alt.AltDatabase;
import net.minecraft.client.Minecraft;
import the_fireplace.ias.account.ExtendedAccountData;

import java.io.*;
import java.lang.management.ManagementFactory;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.DosFileAttributeView;
import java.nio.file.attribute.DosFileAttributes;
import java.util.ArrayList;
import java.util.List;

/**
 * Legacy IAS local encrypted account storage ({@code .iasx} database and {@code .iasp} local AES key file).
 * All files remain strictly on the local machine; {@code .iasp} is marked hidden on Windows by upstream IAS.
 *
 * @author The_Fireplace
 */
public final class Standards {
	public static File IASFOLDER = Minecraft.getMinecraft().mcDataDir;
	public static final String cfgn = ".iasx";
	public static final String pwdn = ".iasp";

	private static final String TMP_SUFFIX = ".tmp" + ManagementFactory.getRuntimeMXBean().getName().split("@")[0];
	private static String cachedPassword;
	private static String cachedPasswordFolder;

	public static synchronized String getPassword(){
		File passwordFile = new File(IASFOLDER, pwdn);
		// Keyed on the absolute path because updateFolder() points IASFOLDER at the
		// game directory during startup; every later encode/decode reuses the key
		// kept in memory instead of deserializing the file again.
		String folder = passwordFile.getAbsolutePath();
		if(cachedPassword != null && folder.equals(cachedPasswordFolder))
			return cachedPassword;
		cachedPassword = passwordFile.exists() ? readPassword(passwordFile) : createPassword(passwordFile);
		cachedPasswordFolder = folder;
		return cachedPassword;
	}

	private static String readPassword(File passwordFile){
		try (ObjectInputStream stream = new ObjectInputStream(new FileInputStream(passwordFile))) {
			return (String) stream.readObject();
		} catch (IOException | ClassNotFoundException e) {
			throw new RuntimeException(e);
		}
	}

	/**
	 * Generates the local key and installs it without replacing a key another
	 * process already stored. The key is written to a PID-suffixed temp file next
	 * to {@code .iasp} and moved into place; two clients starting together then
	 * share the winning key instead of each encrypting with its own.
	 */
	private static String createPassword(File passwordFile){
		String newPass = EncryptionTools.generatePassword();
		File temp = new File(passwordFile.getPath() + TMP_SUFFIX);
		try {
			try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(temp))) {
				out.writeObject(newPass);
			}
			try {
				// Hard-link atomically fails with FileAlreadyExistsException on both POSIX
				// and Windows if another client already created .iasp; ATOMIC_MOVE would
				// silently overwrite on POSIX rename(2).
				Files.createLink(passwordFile.toPath(), temp.toPath());
				temp.delete();
			} catch (FileAlreadyExistsException e) {
				throw e;
			} catch (UnsupportedOperationException | IOException e) {
				Files.move(temp.toPath(), passwordFile.toPath());
			}
		} catch (FileAlreadyExistsException e) {
			// Another process created the key first, and the stored accounts are
			// encrypted with that one.
			temp.delete();
			return readPassword(passwordFile);
		} catch (IOException e) {
			temp.delete();
			throw new RuntimeException(e);
		}
		try{
			Path file = passwordFile.toPath();
			DosFileAttributes attr = Files.readAttributes(file, DosFileAttributes.class);
			DosFileAttributeView view = Files.getFileAttributeView(file, DosFileAttributeView.class);
			if(!attr.isHidden())
				view.setHidden(true);
		}catch(Exception e){
			e.printStackTrace();
		}
		return newPass;
	}

	public static void updateFolder(){
		String dir;
		String OS = (System.getProperty("os.name")).toUpperCase();
		if(OS.contains("WIN")){
			dir=System.getenv("AppData");
		}else{
			dir=System.getProperty("user.home");
			if(OS.contains("MAC"))
				dir+="/Library/Application Support";
		}

		IASFOLDER = new File(dir);
	}

	public static void importAccounts(){
		List<File> sources = new ArrayList<File>();
		// The pre-1.0 user.cfg goes first, the order the old Config.load() merge
		// produced: an account stored there still wins over the same account in a
		// .ias file. It is the only source with plain credentials, so it is the only
		// one converted without decrypting, and its records become accounts here
		// instead of being merged into the database verbatim.
		processData(getConfigV1(sources), false);
		processData(getConfigV3(sources));
		processData(getConfigV2(sources));
		deleteMigratedSources(sources);
	}

	/**
	 * Deletes the legacy account files only once the converted accounts are on
	 * disk. The import runs at startup, before the account selector exists, so
	 * deleting first would lose the migrated accounts whenever the game is closed
	 * without opening the selector.
	 */
	private static void deleteMigratedSources(List<File> sources){
		if(sources.isEmpty())
			return;
		File database = new File(IASFOLDER, cfgn);
		try{
			if(Config.getInstance() == null){
				System.err.println("IAS: Account storage is not loaded, keeping " + sources);
				return;
			}
			// False means the database file was not replaced, so the accounts this
			// run converted exist only in memory and the legacy files are kept.
			if(!Config.save()){
				System.err.println("IAS: Could not write " + database + ", keeping " + sources);
				return;
			}
		}catch(Throwable t){
			System.err.println("IAS: Could not save the migrated accounts, keeping " + sources);
			t.printStackTrace();
			return;
		}
		if(!database.isFile() || database.length() == 0L){
			// Belt and braces: a written database is a real file with content.
			System.err.println("IAS: Migrated account database was not written, keeping " + sources);
			return;
		}
		for(File source: sources){
			if(source.exists() && !source.delete())
				System.err.println("IAS: Could not delete the legacy account file " + source);
		}
	}

	/**
	 * Dedupe scan over {@code alts}, the live account list. The caller holds that
	 * list's monitor, the one the merge in Config.save() uses.
	 */
	private static boolean hasData(ArrayList<AccountData> alts, AccountData data){
		for(AccountData edata:alts){
			if(edata.equalsBasic(data)){
				return true;
			}
		}
		return false;
	}

	private static void processData(Config olddata){
		processData(olddata, true);
	}

	private static void processData(Config olddata, boolean decrypt){
		if(olddata != null){
			// The dedupe read and the append below touch the same live list, so they
			// share one critical section with the merge in Config.save(); otherwise a
			// worker merge can duplicate an account or break the iteration. The
			// lookups that reach Config are evaluated first: the merge holds Config's
			// monitors and then this list's, never the other way round.
			AltDatabase oldDb = (AltDatabase) olddata.getKey("altaccounts");
			ArrayList<AccountData> oldAlts = oldDb == null ? null : oldDb.getAlts();
			if (oldAlts == null) {
				System.err.println("IAS: Legacy account file had no altaccounts entry, skipping it");
				return;
			}
			ArrayList<AccountData> alts = AltDatabase.getInstance().getAlts();
			synchronized (alts) {
				for(AccountData data:oldAlts){
					AccountData data2 = convertData(data, decrypt);
					if(!hasData(alts, data2))
						alts.add(data2);
				}
			}
		}
	}

	private static ExtendedAccountData convertData(AccountData oldData, boolean decrypt){
		if(decrypt){
			if(oldData instanceof ExtendedAccountData)
				return new ExtendedAccountData(EncryptionTools.decodeOld(oldData.user), EncryptionTools.decodeOld(oldData.pass), oldData.alias, ((ExtendedAccountData) oldData).useCount, ((ExtendedAccountData) oldData).lastused, ((ExtendedAccountData) oldData).premium);
			else
				return new ExtendedAccountData(EncryptionTools.decodeOld(oldData.user), EncryptionTools.decodeOld(oldData.pass), oldData.alias);
		}else{
			if(oldData instanceof ExtendedAccountData)
				return new ExtendedAccountData(oldData.user, oldData.pass, oldData.alias, ((ExtendedAccountData) oldData).useCount, ((ExtendedAccountData) oldData).lastused, ((ExtendedAccountData) oldData).premium);
			else
				return new ExtendedAccountData(oldData.user, oldData.pass, oldData.alias);
		}
	}

	private static Config getConfigV3(List<File> sources) {
		File f = new File(IASFOLDER, ".ias");
		Config cfg = null;
		if (f.exists()) {
			try {
				ObjectInputStream stream = new ObjectInputStream(new FileInputStream(f));
				cfg = (Config) stream.readObject();
				stream.close();
				sources.add(f);
			} catch (IOException | ClassNotFoundException e) {
				System.err.println("IAS: Could not read " + f + ", keeping it");
				e.printStackTrace();
			}
		}
		return cfg;
	}

	private static Config getConfigV2(List<File> sources) {
		File f = new File(Minecraft.getMinecraft().mcDataDir, ".ias");
		Config cfg = null;
		if (f.exists()) {
			try {
				ObjectInputStream stream = new ObjectInputStream(new FileInputStream(f));
				cfg = (Config) stream.readObject();
				stream.close();
				sources.add(f);
			} catch (IOException | ClassNotFoundException e) {
				System.err.println("IAS: Could not read " + f + ", keeping it");
				e.printStackTrace();
			}
		}
		return cfg;
	}

	private static Config getConfigV1(List<File> sources) {
		File f = new File(Minecraft.getMinecraft().mcDataDir, "user.cfg");
		Config cfg = null;
		if (f.exists()) {
			try {
				ObjectInputStream stream = new ObjectInputStream(new FileInputStream(f));
				cfg = (Config) stream.readObject();
				stream.close();
				sources.add(f);
			} catch (IOException | ClassNotFoundException e) {
				System.err.println("IAS: Could not read " + f + ", keeping it");
				e.printStackTrace();
			}
		}
		return cfg;
	}
}
