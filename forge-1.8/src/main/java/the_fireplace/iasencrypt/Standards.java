package the_fireplace.iasencrypt;

import com.github.mrebhan.ingameaccountswitcher.tools.Config;
import com.github.mrebhan.ingameaccountswitcher.tools.alt.AccountData;
import com.github.mrebhan.ingameaccountswitcher.tools.alt.AltDatabase;
import net.minecraft.client.Minecraft;
import the_fireplace.ias.account.ExtendedAccountData;

import java.io.*;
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

	public static String getPassword(){
		File passwordFile = new File(IASFOLDER, pwdn);
		if(passwordFile.exists()){
			String pass;
			try {
				ObjectInputStream stream = new ObjectInputStream(new FileInputStream(passwordFile));
				pass = (String) stream.readObject();
				stream.close();
			} catch (IOException | ClassNotFoundException e) {
				throw new RuntimeException(e);
			}
			return pass;
		}else{
			String newPass = EncryptionTools.generatePassword();
			try {
				ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream(passwordFile));
				out.writeObject(newPass);
				out.close();
			} catch (IOException e) {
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
