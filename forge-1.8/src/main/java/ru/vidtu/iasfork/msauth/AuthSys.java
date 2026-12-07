package ru.vidtu.iasfork.msauth;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import org.lwjgl.Sys;

import com.github.mrebhan.ingameaccountswitcher.MR;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.I18n;
import net.minecraft.util.Session;
import the_fireplace.ias.tools.HttpTools;

public class AuthSys {
	private static final Gson gson = new Gson();
	private static final SecureRandom RANDOM = new SecureRandom();
	private static volatile HttpServer srv;
	private static final Object START_LOCK = new Object();
	/** Invalidates in-flight auth threads; bumped by every start(), stop() and stopOwned(). */
	private static final AtomicLong SESSIONS = new AtomicLong();

	public static Gson gson() {
		return gson;
	}
    public static void start(MSAuthScreen gui) {
    	final long session = SESSIONS.incrementAndGet();
    	final String state = randomState();
    	String done = "<html><body><h1>" + I18n.format("ias.msauth.canclosenow") + "</h1></body></html>";
    	new Thread(() -> {
    		try {
    			if (srv != null) {
    				// A live listener from a newer attempt makes this attempt stale;
    				// one left behind by a dead session is reclaimed, not blocking the port.
    				synchronized (START_LOCK) {
    					if (!isActive(session)) return;
    					stopServer();
    				}
    			}
    			gui.setState("ias.msauth.waiting");
    			// Network I/O stays outside START_LOCK: closing the screen calls stop()
    			// on the game thread, which must not wait for the connectivity probe.
    			if (!HttpTools.ping("http://minecraft.net")) throw new MicrosoftAuthException("No intenet connection");
    			if (!isActive(session)) return;
    			synchronized (START_LOCK) {
    				if (!isActive(session)) return;
    				if (srv != null)
    					stopServer(); // listener from a stale session that never cleaned up
         		try {
         			srv = HttpServer.create(new InetSocketAddress(59125), 0);
         		} catch (java.net.BindException busy) {
         			throw new MicrosoftAuthException(I18n.format("ias.msauth.error.portBusy"));
         		}
			srv.createContext("/", new HttpHandler() {
				public void handle(HttpExchange exchange) throws IOException {
					// Loopback only, and only the callback root: a port scan or a favicon
					// request must not consume the single authorization attempt.
					if (exchange.getRemoteAddress() == null
							|| exchange.getRemoteAddress().getAddress() == null
							|| !exchange.getRemoteAddress().getAddress().isLoopbackAddress()) {
						exchange.sendResponseHeaders(403, -1);
						exchange.close();
						return;
					}
					if (!"/".equals(exchange.getRequestURI().getPath())) {
						exchange.sendResponseHeaders(404, -1);
						exchange.close();
						return;
					}
					try {
						gui.setState("ias.msauth.gettingtoken");
						byte[] b = done.getBytes(StandardCharsets.UTF_8);
						exchange.getResponseHeaders().put("Content-Type", Arrays.asList("text/html; charset=UTF-8"));
						exchange.sendResponseHeaders(200, b.length);
						OutputStream os = exchange.getResponseBody();
						os.write(b);
						os.flush();
						os.close();
						String rawQuery = exchange.getRequestURI().getRawQuery();
						Map<String, String> query = parseQuery(rawQuery);
						String code = query.get("code");
						if (code == null) {
							if ("access_denied".equals(query.get("error"))) {
								gui.error(I18n.format("ias.msauth.error.revoked"));
							} else if (rawQuery == null) {
								gui.error("query=null");
							} else {
								gui.error(rawQuery);
							}
						} else if (!stateMatches(state, query.get("state"))) {
							gui.error(I18n.format("ias.msauth.error.state"));
						} else {
							accessTokenStep(code, gui);
						}
					} catch (Throwable t) {
						if (t instanceof MicrosoftAuthException) {
							gui.error(t.getLocalizedMessage());
						} else {
							t.printStackTrace();
							gui.error("Unexpected error: " + t.toString());
						}
					}
					stopOwned(session);
				}
			});
            	srv.start();
    				// A start() can run while the port is being bound: hand the port back
    				// instead of leaving the retry with a listener it does not own.
    				if (!isActive(session)) {
    					stopServer();
    					return;
    				}
    			}
    			if (!isActive(session)) return;
            	Sys.openURL("https://login.live.com/oauth20_authorize.srf" +
                        "?client_id=54fd49e4-2103-4044-9603-2b028c814ec3" +
                        "&response_type=code" +
                        "&scope=XboxLive.signin%20XboxLive.offline_access" +
                        "&redirect_uri=http://localhost:59125" +
                        "&prompt=consent" +
                        "&state=" + URLEncoder.encode(state, "UTF-8"));
        	} catch (Throwable t) {
        		if (t instanceof MicrosoftAuthException) {
					gui.error(t.getLocalizedMessage());
				} else {
					gui.error("Unexpected error: " + t.toString());
					t.printStackTrace();
				}
        		stopOwned(session);
        	}
    	}, "Auth Thread").start();
    }
    
    /**
     * Screen closed or user cancelled: always tears down whatever is live, whoever started it.
     */
    public static void stop() {
    	SESSIONS.incrementAndGet();
    	synchronized (START_LOCK) {
    		stopServer();
    	}
    }

    /**
     * Worker-side cleanup of {@code session} only. A cancelled attempt whose connectivity
     * probe is still in flight must not retire or shut down the listener that the retry
     * already started, so it retires its own token and no-ops once a newer session owns
     * the state.
     */
    private static void stopOwned(long session) {
    	synchronized (START_LOCK) {
    		// Compare-and-set from our own token: never skips over a newer start().
    		if (!SESSIONS.compareAndSet(session, session + 1)) return;
    		stopServer();
    	}
    }

    /** Stops and clears the callback listener. The caller holds {@link #START_LOCK}. */
    private static void stopServer() {
    	try {
    		if (srv != null) {
    			srv.stop(0);
    			srv = null;
    		}
    	} catch (Throwable t) {}
    }

    private static boolean isActive(long session) {
        return SESSIONS.get() == session;
    }

    /**
     * A fresh random state per authorization attempt. {@link SecureRandom} keeps it
     * unpredictable, so a page that guesses the callback URL cannot inject a code.
     */
    private static String randomState() {
        byte[] bytes = new byte[24];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    /** Constant-time compare: the mismatch path must not leak the expected state. */
    private static boolean stateMatches(String expected, String actual) {
        if (expected == null || actual == null) return false;
        return MessageDigest.isEqual(expected.getBytes(StandardCharsets.UTF_8),
                actual.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * Splits a raw query into decoded pairs. Comparing the whole string does not work
     * once {@code state} rides along with {@code code}, and {@code code} is URL-encoded.
     */
    private static Map<String, String> parseQuery(String rawQuery) throws UnsupportedEncodingException {
        Map<String, String> params = new HashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) return params;
        for (String pair : rawQuery.split("&")) {
            if (pair.isEmpty()) continue;
            int eq = pair.indexOf('=');
            String key = eq < 0 ? pair : pair.substring(0, eq);
            String value = eq < 0 ? "" : pair.substring(eq + 1);
            params.put(URLDecoder.decode(key, "UTF-8"), URLDecoder.decode(value, "UTF-8"));
        }
        return params;
    }

    private static void accessTokenStep(String code, MSAuthScreen gui) throws Throwable {
    	PostRequest pr = new PostRequest("https://login.live.com/oauth20_token.srf").header("Content-Type", "application/x-www-form-urlencoded");
        Map<Object, Object> data = new HashMap<>();
        data.put("client_id", "54fd49e4-2103-4044-9603-2b028c814ec3");
        data.put("code", code);
        data.put("grant_type", "authorization_code");
        data.put("redirect_uri", "http://localhost:59125");
        data.put("scope", "XboxLive.signin XboxLive.offline_access");
        pr.post(data);
        if (pr.response() != 200) throw new MicrosoftAuthException("accessToken response: " + pr.response());
        JsonObject tokenJson = gson.fromJson(pr.body(), JsonObject.class);
        String accessToken = tokenJson.get("access_token").getAsString();
        String refreshToken = tokenJson.has("refresh_token") ? tokenJson.get("refresh_token").getAsString() : "";
        xblStep(accessToken, refreshToken, gui);
    }

    private static void xblStep(String token, String refreshToken, MSAuthScreen gui) throws Throwable {
    	gui.setState("ias.msauth.auth");
    	PostRequest pr = new PostRequest("https://user.auth.xboxlive.com/user/authenticate").header("Content-Type", "application/json").header("Accept", "application/json");
        HashMap<Object, Object> map = new HashMap<>();
        HashMap<Object, Object> sub = new HashMap<>();
        sub.put("AuthMethod", "RPS");
        sub.put("SiteName", "user.auth.xboxlive.com");
        sub.put("RpsTicket", "d=" + token);
        map.put("Properties", sub);
        map.put("RelyingParty", "http://auth.xboxlive.com");
        map.put("TokenType", "JWT");
        pr.post(gson.toJson(map));
        if (pr.response() != 200) throw new MicrosoftAuthException("xbl response: " + pr.response());
        xstsStep(gson.fromJson(pr.body(), JsonObject.class).get("Token").getAsString(), refreshToken, gui);
    }

    private static void xstsStep(String xbl, String refreshToken, MSAuthScreen gui) throws Throwable {
    	PostRequest pr = new PostRequest("https://xsts.auth.xboxlive.com/xsts/authorize").header("Content-Type", "application/json").header("Accept", "application/json");
        HashMap<Object, Object> map = new HashMap<>();
        HashMap<Object, Object> sub = new HashMap<>();
        sub.put("SandboxId", "RETAIL");
        sub.put("UserTokens", Arrays.asList(xbl));
        map.put("Properties", sub);
        map.put("RelyingParty", "rp://api.minecraftservices.com/");
        map.put("TokenType", "JWT");
        pr.post(gson.toJson(map));
        if (pr.response() == 401) throw new MicrosoftAuthException(I18n.format("ias.msauth.error.noxbox"));
        if (pr.response() != 200) throw new MicrosoftAuthException("xsts response: " + pr.response());
        JsonObject jo = gson.fromJson(pr.body(), JsonObject.class);
        minecraftTokenStep(jo.getAsJsonObject("DisplayClaims").getAsJsonArray("xui").get(0)
        		.getAsJsonObject().get("uhs").getAsString(), jo.get("Token").getAsString(), refreshToken, gui);
    }

    private static void minecraftTokenStep(String xbl, String xsts, String refreshToken, MSAuthScreen gui) throws Throwable {
    	PostRequest pr = new PostRequest("https://api.minecraftservices.com/authentication/login_with_xbox").header("Content-Type", "application/json").header("Accept", "application/json");
        Map<Object, Object> map = new HashMap<Object, Object>();
        map.put("identityToken", "XBL3.0 x=" + xbl + ";" + xsts);
        pr.post(gson.toJson(map));
        if (pr.response() != 200) throw new MicrosoftAuthException("minecraftToken response: " + pr.response());
        minecraftStoreVerify(gson.fromJson(pr.body(), JsonObject.class).get("access_token").getAsString(), refreshToken, gui);
    }

    private static void minecraftStoreVerify(String token, String refreshToken, MSAuthScreen gui) throws Throwable {
    	gui.setState("ias.msauth.verify");
    	GetRequest gr = new GetRequest("https://api.minecraftservices.com/entitlements/mcstore").header("Authorization", "Bearer " + token);
        gr.get();
        if (gr.response() != 200) throw new MicrosoftAuthException("minecraftStore response: " + gr.response());
        if (gson.fromJson(gr.body(), JsonObject.class).getAsJsonArray("items").size() == 0) throw new MicrosoftAuthException(I18n.format("ias.msauth.error.gamenotowned"));
        minecraftProfileVerify(token, refreshToken, gui);
    }

    private static void minecraftProfileVerify(String token, String refreshToken, MSAuthScreen gui) throws Throwable {
    	GetRequest gr = new GetRequest("https://api.minecraftservices.com/minecraft/profile").header("Authorization", "Bearer " + token);
        gr.get();
        if (gr.response() != 200) throw new MicrosoftAuthException("minecraftProfile response: " + gr.response());
        JsonObject jo = gson.fromJson(gr.body(), JsonObject.class);
        String name = (String) jo.get("name").getAsString();
        String uuid = (String) jo.get("id").getAsString();
        Minecraft mc = Minecraft.getMinecraft();
        mc.addScheduledTask(() -> {
        	if (mc.currentScreen != gui) return;
			try {
				MR.setSession(new Session(name, uuid, token, "mojang"));
				the_fireplace.ias.account.ExtendedAccountData data = the_fireplace.ias.account.ExtendedAccountData.cookieSession(name, token, uuid, refreshToken);
				data.premium = the_fireplace.ias.enums.EnumBool.TRUE;
				the_fireplace.ias.account.ExtendedAccountData.replaceOrAddCookieAccount(
						com.github.mrebhan.ingameaccountswitcher.tools.alt.AltDatabase.getInstance(), data);
				com.github.mrebhan.ingameaccountswitcher.tools.Config.save();
			} catch (Exception e) {
				e.printStackTrace();
			}
        	mc.displayGuiScreen(null);
        });
    }
    
    public static class MicrosoftAuthException extends Exception {
    	private static final long serialVersionUID = 1L;
    	public MicrosoftAuthException() {}
		public MicrosoftAuthException(String s) {
			super(s);
		}
    }
}
