package the_fireplace.ias.tools;

import the_fireplace.ias.legacysupport.ILegacyCompat;
import the_fireplace.ias.legacysupport.NewJava;
import the_fireplace.ias.legacysupport.OldJava;

public class JavaTools {
	/**
	 * Feature version of the running JVM: 8 for "1.8.0_392", 9 for "1.9.0-ea",
	 * 21 for "21" and "21.0.1", 25 for "25.0.1".
	 * Must never throw: account data takes its timestamp from {@link #getJavaCompat()},
	 * so a version string without the legacy "1." prefix must not break account creation.
	 */
	private static int getJavaVersion(){
		String version = System.getProperty("java.version");
		if(version == null)
			return 0;
		int major = leadingNumber(version, 0);
		if(major < 0)
			return 0;
		// Java 1.0-1.8 report "1.<feature>.<update>"; 9 and later report the feature version alone.
		if(major != 1)
			return major;
		int feature = leadingNumber(version, version.indexOf('.') + 1);
		return feature < 0 ? 1 : feature;
	}
	/** Reads the digits starting at {@code from}, or -1 when there are none or too many for an int. */
	private static int leadingNumber(String s, int from){
		int end = from;
		while(end < s.length() && Character.isDigit(s.charAt(end)))
			end++;
		if(end == from)
			return -1;
		try{
			return Integer.parseInt(s.substring(from, end));
		}catch(NumberFormatException tooLong){
			return -1;
		}
	}
	public static ILegacyCompat getJavaCompat(){
		if(getJavaVersion() >= 8){
			return new NewJava();
		}else{
			return new OldJava();
		}
	}
}
