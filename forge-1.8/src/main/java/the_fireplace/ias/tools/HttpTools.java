package the_fireplace.ias.tools;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLConnection;

public class HttpTools {
	/**
	 * A connectivity probe must never hang: callers use it on the game thread and
	 * on the auth thread, where an unbounded connect would freeze the game or
	 * block a screen close.
	 */
	private static final int TIMEOUT = 5000;

	public static boolean ping(String url){
		URLConnection con = null;
		try{
			con = new URL(url).openConnection();
			con.setConnectTimeout(TIMEOUT);
			con.setReadTimeout(TIMEOUT);
			con.connect();
			return true;
		}catch(IOException e){
			return false;
		}finally{
			if(con instanceof HttpURLConnection)
				((HttpURLConnection) con).disconnect();
		}
	}
}
