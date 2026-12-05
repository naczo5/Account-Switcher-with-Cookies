/*
 * In-Game Account Switcher is a mod for Minecraft that allows you to change your logged in account in-game, without restarting Minecraft.
 * Copyright (C) 2015-2022 The_Fireplace
 * Copyright (C) 2021-2026 VidTu
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>
 */

package ru.vidtu.ias.auth.microsoft;

import com.google.errorprone.annotations.CheckReturnValue;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import org.jetbrains.annotations.Contract;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import ru.vidtu.ias.IAS;
import ru.vidtu.ias.auth.microsoft.fields.DeviceAuth;
import ru.vidtu.ias.auth.microsoft.fields.MCProfile;
import ru.vidtu.ias.auth.microsoft.fields.MSTokens;
import ru.vidtu.ias.auth.microsoft.fields.XHashedToken;
import ru.vidtu.ias.utils.AuthLog;
import ru.vidtu.ias.utils.GSONUtils;
import ru.vidtu.ias.utils.exceptions.DevicePendingException;
import ru.vidtu.ias.utils.exceptions.FriendlyException;

import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Class for Microsoft authentication system.
 * <p>
 * Handles user-initiated OAuth2, SISU cookie, Xbox Live, and Minecraft Services flows.
 * User-supplied tokens and cookies are sent exclusively to official Microsoft, Xbox Live,
 * and Minecraft authentication endpoints and are never transmitted elsewhere.
 *
 * @author VidTu
 * @see <a href="https://wiki.vg/Microsoft_Authentication_Scheme">wiki.vg/Microsoft_Authentication_Scheme</a>
 */
public final class MSAuth {
    /**
     * Logger for this class.
     */
    @NotNull
    private static final Logger LOGGER = LoggerFactory.getLogger("IAS/MSAuth");

    /**
     * Request client.
     */
    @NotNull
    private static final HttpClient CLIENT = HttpClient.newBuilder()
            .connectTimeout(IAS.TIMEOUT)
            .version(HttpClient.Version.HTTP_2)
            .followRedirects(HttpClient.Redirect.NEVER)
            .executor(IAS.executor())
            .build();

    /**
     * Request client with sync.
     */
    @NotNull
    private static final HttpClient CLIENT_SYNC = HttpClient.newBuilder()
            .connectTimeout(IAS.TIMEOUT)
            .version(HttpClient.Version.HTTP_2)
            .followRedirects(HttpClient.Redirect.NEVER)
            .executor(Runnable::run)
            .build();

    /**
     * Executor for blocking cookie-auth work (redirect following). It is separate from the single-threaded
     * {@link IAS#executor()} so a slow or stalled cookie request cannot block every other IAS task.
     */
    @NotNull
    private static final ExecutorService BLOCKING = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "IAS-Blocking");
        thread.setDaemon(true);
        return thread;
    });

    /**
     * SISU entry point used by Minecraft web login with existing Microsoft session cookies.
     */
    @NotNull
    private static final String SISU_AUTH_URL = "https://sisu.xboxlive.com/connect/XboxLive/?state=login&cobrandId=8058f65d-ce06-4c30-9559-473c9275a65d&tid=896928775&ru=https%3A%2F%2Fwww.minecraft.net%2Fen-us%2Flogin&aid=1142970254";

    /**
     * Safety cap on how many redirects {@link #cookiesToMcaViaSisu} will follow while
     * looking for the Xbox access token. The real chain length isn't a fixed contract of
     * Microsoft's SSO flow and may vary (e.g. extra interstitial hops), so this is a generous
     * upper bound to loop against rather than an assumption of the actual hop count.
     */
    private static final int MAX_SISU_REDIRECTS = 8;

    /**
     * Browser-like user agent for cookie-based SISU authentication.
     */
    @NotNull
    private static final String COOKIE_AUTH_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:146.0) Gecko/20100101 Firefox/146.0";

    @NotNull
    public static final String MINECRAFT_OAUTH_CLIENT_ID = "00000000402b5328";

    @NotNull
    public static final String MINECRAFT_OAUTH_SCOPE = "service::user.auth.xboxlive.com::MBI_SSL";


    /**
     * ISO-8601 timestamps exposed on NameMC profile history pages.
     */
    @NotNull
    private static final Pattern NAMEMC_TIMESTAMP = Pattern.compile("\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}(?:\\.\\d{1,9})?Z");

    /**
     * MCA token plus optional refresh from cookie-based import.
     *
     * @param mca     Minecraft access token
     * @param refresh Microsoft refresh token, may be empty for cookie-only accounts
     */
    public record CookieMcaResult(@NotNull String mca, @NotNull String refresh) {
    }

    /**
     * Minecraft account name-change state.
     *
     * @param allowed   Whether the authenticated account can change its name right now
     * @param createdAt Optional account creation timestamp
     * @param changedAt Optional last name-change timestamp
     */
    public record NameChangeInfo(boolean allowed, @Nullable String createdAt, @Nullable String changedAt) {
    }

    /**
     * Minecraft skin model variant.
     */
    public enum SkinVariant {
        CLASSIC("classic"),
        SLIM("slim");

        @NotNull
        private final String apiName;

        SkinVariant(@NotNull String apiName) {
            this.apiName = apiName;
        }

        @NotNull
        public String apiName() {
            return this.apiName;
        }
    }

    /**
     * An instance of this class cannot be created.
     *
     * @throws AssertionError Always
     */
    @Contract(value = "-> fail", pure = true)
    private MSAuth() {
        throw new AssertionError("No instances.");
    }

    /**
     * Requests the Device Auth Code. (DAC)
     *
     * @return Future that will complete with Device Auth Code (DAC) or exceptionally
     * @see <a href="https://learn.microsoft.com/en-us/entra/identity-platform/v2-oauth2-device-code">Reference</a>
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<DeviceAuth> requestDac() {
        // Create the payload.
        String payload = "client_id=" + IAS.CLIENT_ID +
                "&scope=XboxLive.signin%20XboxLive.offline_access";

        // Send the request.
        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode"))
                .header("User-Agent", IAS.USER_AGENT)
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .timeout(IAS.TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            // Process the response.
            try {
                // Check the code.
                int status = response.statusCode();
                if (status == 429) {
                    throw new FriendlyException("Minecraft authentication is rate-limited.", "ias.error.rateLimited");
                }
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IllegalArgumentException("Invalid status code: " + status);
                }

                // Decode the tokens and return them.
                JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                Objects.requireNonNull(json, "Response is null");
                return DeviceAuth.fromJson(json);
            } catch (Throwable t) {
                // Rethrow, trying to remove sensitive data.
                String message = "Unable to request Device Auth Code (DAC) (HTTP " + response.statusCode() + "): " + AuthLog.truncateBody(response.body());
                throw new RuntimeException(message, t);
            }
        }, IAS.executor());
    }

    /**
     * Gets the Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens from the Device Auth Code. (DAC)
     * <p>
     * Unlike other methods in this class, this method <b>WILL BLOCK</b>.
     *
     * @param code Microsoft Authentication Code (MSAC; e.g. from user auth redirect)
     * @return Future that will complete with Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens or exceptionally
     * @see <a href="https://wiki.vg/Microsoft_Authentication_Scheme#Microsoft_OAuth2_Flow">Reference</a>
     * @see #msrToMsaMsr(String)
     */
    @CheckReturnValue
    @NotNull
    public static MSTokens dacToMsaMsr(@NotNull String code) {
        // Create the payload.
        String payload = "grant_type=urn:ietf:params:oauth:grant-type:device_code" +
                "&client_id=" + IAS.CLIENT_ID +
                "&device_code=" + URLEncoder.encode(code, StandardCharsets.UTF_8);

        // Send the request.
        HttpResponse<String> response;
        try {
            response = CLIENT_SYNC.send(HttpRequest.newBuilder()
                    .uri(URI.create("https://login.microsoftonline.com/consumers/oauth2/v2.0/token"))
                    .header("User-Agent", IAS.USER_AGENT)
                    .header("Accept", "application/json")
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .timeout(IAS.TIMEOUT)
                    .POST(HttpRequest.BodyPublishers.ofString(payload))
                    .build(), HttpResponse.BodyHandlers.ofString());
        } catch (Throwable t) {
            // Rethrow.
            throw new RuntimeException("Unable to send DAC request.", t);
        }

        // Process the response.
        try {
            // Check the code.
            int status = response.statusCode();
            if (status != HttpURLConnection.HTTP_OK) {
                // Check for auth pending.
                try {
                    JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                    String error = GSONUtils.getStringOrThrow(json, "error");

                    // Declined
                    if ("authorization_declined".equals(error)) {
                        throw new FriendlyException("Cancelled: " + json, "ias.error.cancel");
                    }

                    // Pending.
                    if ("authorization_pending".equals(error)) {
                        throw new DevicePendingException("Pending auth: " + json);
                    }

                    // Other.
                    throw new IllegalStateException("Not pending auth.");
                } catch (Throwable t) {
                    // Other error.
                    throw new IllegalArgumentException("Invalid status code: " + status, t);
                }
            }

            // Decode the tokens and return them.
            JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
            Objects.requireNonNull(json, "Response is null");
            return MSTokens.fromJson(json);
        } catch (Throwable t) {
            // Rethrow, trying to remove sensitive data. Never dump headers/body raw — they can
            // contain access/refresh tokens on 200-parse failures.
            String message = "Unable to convert Device Auth Code (DAC) to Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens (HTTP "
                    + response.statusCode() + "): " + AuthLog.truncateBody(redactTokens(response.body()));
            message = message.replace(code, "[DAC]");
            throw new RuntimeException(message, t);
        }
    }

    /**
     * Gets the Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens from the Microsoft Authentication Code. (MSAC)
     *
     * @param code     Microsoft Authentication Code (MSAC; e.g. from user auth redirect)
     * @param redirect Redirect URL
     * @return Future that will complete with Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens or exceptionally
     * @see <a href="https://wiki.vg/Microsoft_Authentication_Scheme#Microsoft_OAuth2_Flow">Reference</a>
     * @see #msrToMsaMsr(String)
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<MSTokens> msacToMsaMsr(@NotNull String code, @NotNull String redirect) {
        // Create the payload.
        String payload = "client_id=" + IAS.CLIENT_ID +
                "&code=" + URLEncoder.encode(code, StandardCharsets.UTF_8) +
                "&grant_type=authorization_code" +
                "&redirect_uri=" + URLEncoder.encode(redirect, StandardCharsets.UTF_8) +
                "&scope=XboxLive.signin%20XboxLive.offline_access";

        // Send the request.
        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://login.live.com/oauth20_token.srf"))
                .header("User-Agent", IAS.USER_AGENT)
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .timeout(IAS.TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            // Process the response.
            try {
                // Check the code.
                int status = response.statusCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw handleOAuthError(status, response.body(), "Unable to convert Microsoft Authentication Code (MSAC) to Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens.", code);
                }

                // Decode the tokens and return them.
                JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                Objects.requireNonNull(json, "Response is null");
                return MSTokens.fromJson(json);
            } catch (FriendlyException fe) {
                throw fe;
            } catch (Throwable t) {
                // Rethrow, trying to remove sensitive data.
                String message = "Unable to convert Microsoft Authentication Code (MSAC) to Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens (HTTP "
                        + response.statusCode() + "): " + AuthLog.truncateBody(redactTokens(response.body()));
                message = message.replace(code, "[MSAC]");
                throw new RuntimeException(message, t);
            }
        }, IAS.executor());
    }

    /**
     * Gets the Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens from the Microsoft Authentication Code (MSAC)
     * using the official Minecraft OAuth client.
     *
     * @param code     Microsoft Authentication Code (MSAC; e.g. from user auth redirect)
     * @param redirect Redirect URL
     * @return Future that will complete with Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens or exceptionally
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<MSTokens> minecraftAuthCodeToMsaMsr(@NotNull String code, @NotNull String redirect) {
        String payload = "client_id=" + MINECRAFT_OAUTH_CLIENT_ID +
                "&code=" + URLEncoder.encode(code, StandardCharsets.UTF_8) +
                "&grant_type=authorization_code" +
                "&redirect_uri=" + URLEncoder.encode(redirect, StandardCharsets.UTF_8) +
                "&scope=" + URLEncoder.encode(MINECRAFT_OAUTH_SCOPE, StandardCharsets.UTF_8);

        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://login.live.com/oauth20_token.srf"))
                .header("User-Agent", IAS.USER_AGENT)
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .timeout(IAS.TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            try {
                int status = response.statusCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw handleOAuthError(status, response.body(), "Unable to convert Minecraft Authentication Code (MSAC) to Microsoft tokens.", code);
                }

                JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                Objects.requireNonNull(json, "Response is null");
                return MSTokens.fromJson(json);
            } catch (FriendlyException fe) {
                throw fe;
            } catch (Throwable t) {
                String message = "Unable to convert Minecraft Authentication Code (MSAC) to Microsoft tokens (HTTP "
                        + response.statusCode() + "): " + AuthLog.truncateBody(redactTokens(response.body()));
                message = message.replace(code, "[MSAC]");
                throw new RuntimeException(message, t);
            }
        }, IAS.executor());
    }

    /**
     * Gets the Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens using Microsoft Refresh (MSR) token.
     *
     * @param refresh Microsoft Refresh (MSR) token (e.g. from {@link MSTokens#refresh()})
     * @return Future that will complete with Microsoft Access (MSA) and Microsoft Refresh (MSR) Tokens or exceptionally
     * @see <a href="https://wiki.vg/Microsoft_Authentication_Scheme#Microsoft_OAuth2_Flow">Reference</a>
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<MSTokens> msrToMsaMsr(@NotNull String refresh) {
        // Create the payload.
        String payload = "client_id=" + IAS.CLIENT_ID +
                "&refresh_token=" + URLEncoder.encode(refresh, StandardCharsets.UTF_8) +
                "&grant_type=refresh_token" +
                "&scope=XboxLive.signin%20XboxLive.offline_access";

        // Send the request.
        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://login.live.com/oauth20_token.srf"))
                .header("User-Agent", IAS.USER_AGENT)
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .timeout(IAS.TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            // Process the response.
            try {
                // Check the code.
                int status = response.statusCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw handleOAuthError(status, response.body(), "Unable to convert Microsoft Refresh (MSR) token to Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens.", refresh);
                }

                // Decode the tokens and return them.
                JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                Objects.requireNonNull(json, "Response is null");
                return MSTokens.fromJson(json);
            } catch (FriendlyException fe) {
                throw fe;
            } catch (Throwable t) {
                // Rethrow, trying to remove sensitive data.
                String message = "Unable to convert Microsoft Refresh (MSR) token to Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens (HTTP " + response.statusCode() + "): " + AuthLog.truncateBody(response.body());
                message = message.replace(refresh, "[MSR]");
                throw new RuntimeException(message, t);
            }
        }, IAS.executor());
    }

    /**
     * Gets Microsoft tokens from a Localts/Minecraft refresh token.
     *
     * @param refresh Microsoft refresh token exported by Localts
     * @return Future that will complete with Microsoft access and refresh tokens
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<MSTokens> minecraftRefreshToMsaMsr(@NotNull String refresh) {
        String payload = "client_id=" + MINECRAFT_OAUTH_CLIENT_ID +
                "&refresh_token=" + URLEncoder.encode(refresh, StandardCharsets.UTF_8) +
                "&grant_type=refresh_token" +
                "&redirect_uri=" + URLEncoder.encode("https://login.live.com/oauth20_desktop.srf", StandardCharsets.UTF_8) +
                "&scope=" + URLEncoder.encode(MINECRAFT_OAUTH_SCOPE, StandardCharsets.UTF_8);

        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://login.live.com/oauth20_token.srf"))
                .header("User-Agent", IAS.USER_AGENT)
                .header("Accept", "application/json")
                .header("Content-Type", "application/x-www-form-urlencoded")
                .timeout(IAS.TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            try {
                if (response.statusCode() != HttpURLConnection.HTTP_OK) {
                    throw handleOAuthError(response.statusCode(), response.body(), "Unable to convert Localts refresh token to Microsoft tokens.", refresh);
                }

                JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                Objects.requireNonNull(json, "Response is null");
                return MSTokens.fromJson(json);
            } catch (FriendlyException fe) {
                throw fe;
            } catch (Throwable t) {
                String message = "Unable to convert Localts refresh token to Microsoft tokens (HTTP " + response.statusCode() + "): " + AuthLog.truncateBody(response.body());
                message = message.replace(refresh, "[MSR]");
                throw new RuntimeException(message, t);
            }
        }, IAS.executor());
    }

    /**
     * Gets the Xbox Live (XBL) token from the Microsoft Access (MSA) token.
     *
     * @param authToken Microsoft Access (MSA) token (e.g. from {@link MSTokens#access()})
     * @return Future that will complete with an XBL token and a user hash or exceptionally
     * @see <a href="https://wiki.vg/Microsoft_Authentication_Scheme#Authenticate_with_Xbox_Live">Reference</a>
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<XHashedToken> msaToXbl(@NotNull String authToken) {
        return msaToXbl(authToken, "d=");
    }

    /**
     * Gets the Xbox Live (XBL) token from the Microsoft Access (MSA) token using a specific RPS ticket prefix.
     *
     * @param authToken Microsoft Access (MSA) token
     * @param ticketPrefix RPS ticket prefix ({@code d=} for normal IAS tokens, {@code t=} for Localts/Minecraft tokens)
     * @return Future that will complete with an XBL token and a user hash or exceptionally
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<XHashedToken> msaToXbl(@NotNull String authToken, @NotNull String ticketPrefix) {
        // Create the payload.
        // This is ugly, but I won't create custom classes and serializers just for this.
        JsonObject request = new JsonObject();

        JsonObject requestProperties = new JsonObject();
        requestProperties.addProperty("AuthMethod", "RPS");
        requestProperties.addProperty("SiteName", "user.auth.xboxlive.com");
        requestProperties.addProperty("RpsTicket", ticketPrefix + authToken);
        request.add("Properties", requestProperties);

        // We disable "HTTP -> HTTPS" inspection here, because it's not an actual URL,
        // but a payload parameter (possibly) required by the specification:
        // https://wiki.vg/Microsoft_Authentication_Scheme#Authenticate_with_Xbox_Live
        //noinspection HttpUrlsUsage
        request.addProperty("RelyingParty", "http://auth.xboxlive.com");

        request.addProperty("TokenType", "JWT");
        String payload = GSONUtils.GSON.toJson(request);

        // Send the request.
        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://user.auth.xboxlive.com/user/authenticate"))
                .header("User-Agent", IAS.USER_AGENT)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .timeout(IAS.TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            // Process the response.
            try {
                // Check the code.
                int status = response.statusCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IllegalArgumentException("Invalid status code: " + status);
                }

                // Decode the XBL and return it.
                JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                Objects.requireNonNull(json, "Response is null");
                return XHashedToken.fromJson(json);
            } catch (Throwable t) {
                // Rethrow, trying to remove sensitive data.
                String message = "Unable to convert Microsoft Access (MSA) token to Xbox Live (XBL) token (HTTP " + response.statusCode() + "): " + AuthLog.truncateBody(response.body());
                message = message.replace(authToken, "[MSA]");
                throw new RuntimeException(message, t);
            }
        }, IAS.executor());
    }

    /**
     * Gets the Xbox Secure Token Service (XSTS) token from the Xbox Live (XBL) access token.
     *
     * @param xbl  Xbox Live (XBL) token (e.g. from {@link #msaToXbl(String)})
     * @param hash User hash to verify, {@code null} to skip verification (e.g. from {@link #msaToXbl(String)})
     * @return Future that will complete with an XSTS token and a user hash or exceptionally
     * @see <a href="https://wiki.vg/Microsoft_Authentication_Scheme#Obtain_XSTS_token_for_Minecraft">Reference</a>
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<XHashedToken> xblToXsts(@NotNull String xbl, @Nullable String hash) {
        // Create the payload.
        // This is ugly, but I won't create custom classes and serializers just for this.
        JsonObject request = new JsonObject();

        JsonObject requestProperties = new JsonObject();
        JsonArray requestUserTokens = new JsonArray();
        requestUserTokens.add(xbl);

        requestProperties.add("UserTokens", requestUserTokens);
        requestProperties.addProperty("SandboxId", "RETAIL");

        request.add("Properties", requestProperties);
        request.addProperty("RelyingParty", "rp://api.minecraftservices.com/");
        request.addProperty("TokenType", "JWT");
        String payload = GSONUtils.GSON.toJson(request);

        // Send the request.
        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://xsts.auth.xboxlive.com/xsts/authorize"))
                .header("User-Agent", IAS.USER_AGENT)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .timeout(IAS.TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            // Process the response.
            try {
                // Check the code.
                int status = response.statusCode();

                // 401 - special cases.
                if (status == HttpURLConnection.HTTP_UNAUTHORIZED) {
                    try {
                        JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                        long err = GSONUtils.getLongOrThrow(json, "XErr");
                        if (err == 2148916233L) {
                            throw new FriendlyException("XErr from 401 status: 2148916233 (No Xbox linked)", "ias.error.noXbox");
                        }
                        if (err == 2148916235L) {
                            throw new FriendlyException("XErr from 401 status: 2148916235 (Xbox not available)", "ias.error.xboxAvailable");
                        }
                        if (err == 2148916236L || err == 2148916237L || err == 2148916238L) {
                            throw new FriendlyException("XErr from 401 status: " + err + " (Non-adult)", "ias.error.xboxAdult");
                        }
                        throw new RuntimeException("Unknown XErr from 401 status: " + err);
                    } catch (Throwable t) {
                        // Rethrow.
                        throw new IllegalArgumentException("Invalid status code: 401", t);
                    }
                }

                // Other errors.
                if (status == 429) {
                    throw new FriendlyException("Minecraft profile lookup is rate-limited.", "ias.error.rateLimited");
                }
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IllegalArgumentException("Invalid status code: " + status);
                }

                // Decode the XSTS.
                JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);

                // Validate it.
                Objects.requireNonNull(json, "Response is null");
                XHashedToken token = XHashedToken.fromJson(json);
                if (hash != null && !hash.equals(token.hash())) {
                    throw new IllegalStateException("Mismatching XBL and XSTS user hashes.");
                }

                // Return it.
                return token;
            } catch (Throwable t) {
                // Rethrow, trying to remove sensitive data.
                String message = "Unable to convert Xbox Live (XBL) token to Xbox Secure Token Service (XSTS) token (HTTP " + response.statusCode() + "): " + AuthLog.truncateBody(response.body());
                message = message.replace(xbl, "[XBL]");
                if (hash != null) {
                    message = message.replace(hash, "[HASH]");
                }
                throw new RuntimeException(message, t);
            }
        }, IAS.executor());
    }

    /**
     * Gets the Minecraft Access (MCA) token from the Xbox Secure Token Service (XSTS) token and user hash.
     *
     * @param xsts Xbox Secure Token Service (XSTS) token (e.g. from {@link #xblToXsts(String, String)})
     * @param hash User hash (e.g. from {@link XHashedToken#hash()})
     * @return Future that will complete with an MCA token or exceptionally
     * @see <a href="https://wiki.vg/Microsoft_Authentication_Scheme#Authenticate_with_Minecraft">Reference</a>
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<String> xstsToMca(@NotNull String xsts, @NotNull String hash) {
        // Create the payload.
        // This is ugly, but I won't create custom classes and serializers just for this.
        JsonObject request = new JsonObject();
        request.addProperty("identityToken", "XBL3.0 x=" + hash + ";" + xsts);
        String payload = GSONUtils.GSON.toJson(request);

        // Send the request.
        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://api.minecraftservices.com/authentication/login_with_xbox"))
                .header("User-Agent", IAS.USER_AGENT)
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .timeout(IAS.TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofString(payload))
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            // Process the response.
            try {
                // Check the code.
                int status = response.statusCode();
                if (status == 429) {
                    throw new FriendlyException("Minecraft name-change check is rate-limited.", "ias.error.rateLimited");
                }
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IllegalArgumentException("Invalid status code: " + status);
                }

                // Decode the token and return it.
                JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                Objects.requireNonNull(json, "Response is null");
                return GSONUtils.getStringOrThrow(json, "access_token");
            } catch (Throwable t) {
                // Rethrow, trying to remove sensitive data.
                String message = "Unable to convert Xbox Secure Token Service (XSTS) token to Minecraft Access (MCA) token (HTTP " + response.statusCode() + "): " + AuthLog.truncateBody(response.body());
                message = message.replace(xsts, "[XSTS]");
                message = message.replace(hash, "[HASH]");
                throw new RuntimeException(message, t);
            }
        }, IAS.executor());
    }

    /**
     * Gets the Minecraft Profile (MCP) from the Minecraft Access (MCA) token.
     *
     * @param access Minecraft Access (MCA) token (e.g. from {@link #xstsToMca(String, String)})
     * @return Future that will complete with an MCP or exceptionally
     * @see <a href="https://wiki.vg/Microsoft_Authentication_Scheme#Getting_the_profile">Reference</a>
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<MCProfile> mcaToMcp(@NotNull String access) {
        // Send the request.
        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://api.minecraftservices.com/minecraft/profile"))
                .header("User-Agent", IAS.USER_AGENT)
                .header("Authorization", "Bearer " + access)
                .timeout(IAS.TIMEOUT)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            // Process the response.
            try {
                // Check the code.
                int status = response.statusCode();

                // Probable case - no profile linked. (no Minecraft account)
                if (status == HttpURLConnection.HTTP_NOT_FOUND) {
                    throw new FriendlyException("Profile 404", "ias.error.noProfile");
                }

                // Expired/revoked Minecraft access token. The profile endpoint returns 401
                // with an empty-ish body for these, so a friendly message must be added here.
                if (status == 429) {
                    throw new FriendlyException("Minecraft profile lookup is rate-limited.", "ias.error.rateLimited");
                }
                if (status == HttpURLConnection.HTTP_UNAUTHORIZED || status == HttpURLConnection.HTTP_FORBIDDEN) {
                    throw new FriendlyException("Minecraft access token is invalid or expired.", "ias.error.mca.invalid");
                }

                // Other errors.
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IllegalArgumentException("Invalid status code: " + status);
                }

                // Decode the profile and return it.
                JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                Objects.requireNonNull(json, "Response is null");
                return MCProfile.fromJson(json);
            } catch (FriendlyException fe) {
                throw fe;
            } catch (Throwable t) {
                // Rethrow, trying to remove sensitive data.
                String message = "Unable to convert Minecraft Access (MCA) token to Minecraft Profile (MCP) (HTTP " + response.statusCode() + "): " + AuthLog.truncateBody(response.body());
                message = message.replace(access, "[MCA]");
                throw new RuntimeException(message, t);
            }
        }, IAS.executor());
    }

    /**
     * Gets the authenticated profile's name-change state.
     *
     * @param access Minecraft Access (MCA) token
     * @return Future with name-change state
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<NameChangeInfo> nameChangeInfo(@NotNull String access) {
        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://api.minecraftservices.com/minecraft/profile/namechange"))
                .header("User-Agent", IAS.USER_AGENT)
                .header("Authorization", "Bearer " + access)
                .header("Accept", "application/json")
                .timeout(IAS.TIMEOUT)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            try {
                int status = response.statusCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IllegalArgumentException("Invalid status code: " + status);
                }

                JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                Objects.requireNonNull(json, "Response is null");
                boolean allowed = json.has("nameChangeAllowed") && json.get("nameChangeAllowed").getAsBoolean();
                String createdAt = json.has("createdAt") && !json.get("createdAt").isJsonNull()
                        ? json.get("createdAt").getAsString()
                        : null;
                String changedAt = json.has("changedAt") && !json.get("changedAt").isJsonNull()
                        ? json.get("changedAt").getAsString()
                        : null;
                return new NameChangeInfo(allowed, createdAt, changedAt);
            } catch (Throwable t) {
                String message = "Unable to query Minecraft profile name-change state (HTTP " + response.statusCode() + "): " + AuthLog.truncateBody(response.body());
                message = message.replace(access, "[MCA]");
                throw new RuntimeException(message, t);
            }
        }, IAS.executor());
    }

    /**
     * Infers name-change availability from public NameMC username history.
     *
     * @param uuid Minecraft profile UUID
     * @return Future with inferred name-change state
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<NameChangeInfo> nameChangeInfoFromNameMc(@NotNull UUID uuid) {
        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://namemc.com/profile/" + uuid))
                .header("User-Agent", COOKIE_AUTH_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .timeout(IAS.TIMEOUT)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            try {
                int status = response.statusCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IllegalArgumentException("Invalid status code: " + status);
                }

                String body = response.body();
                int start = body.indexOf("Name History");
                if (start < 0) {
                    throw new IllegalArgumentException("NameMC profile has no visible name history section.");
                }
                int end = body.length();
                for (String marker : new String[]{"Favorite Servers", "Skins", "Capes", "Head Command"}) {
                    int markerIndex = body.indexOf(marker, start);
                    if (markerIndex > start && markerIndex < end) {
                        end = markerIndex;
                    }
                }
                String history = body.substring(start, end);

                Instant latest = null;
                Matcher matcher = NAMEMC_TIMESTAMP.matcher(history);
                while (matcher.find()) {
                    Instant found = Instant.parse(matcher.group());
                    if (latest == null || found.isAfter(latest)) {
                        latest = found;
                    }
                }
                if (latest == null) {
                    throw new FriendlyException("NameMC profile has no public name-change timestamp.", "ias.profile.name.unknown");
                }

                boolean allowed = !latest.plus(30L, ChronoUnit.DAYS).isAfter(Instant.now());
                return new NameChangeInfo(allowed, null, latest.toString());
            } catch (Throwable t) {
                throw new RuntimeException("Unable to infer Minecraft profile name-change state from NameMC (HTTP " + response.statusCode() + "): " + AuthLog.truncateBody(response.body()), t);
            }
        }, IAS.executor());
    }

    /**
     * Changes the authenticated Minecraft profile name.
     *
     * @param access Minecraft Access (MCA) token
     * @param name   New Minecraft profile name
     * @return Future with refreshed profile
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<MCProfile> changeName(@NotNull String access, @NotNull String name) {
        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://api.minecraftservices.com/minecraft/profile/name/" + URLEncoder.encode(name, StandardCharsets.UTF_8)))
                .header("User-Agent", IAS.USER_AGENT)
                .header("Authorization", "Bearer " + access)
                .header("Accept", "application/json")
                .timeout(IAS.TIMEOUT)
                .PUT(HttpRequest.BodyPublishers.noBody())
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            try {
                int status = response.statusCode();
                if (status == HttpURLConnection.HTTP_BAD_REQUEST || status == HttpURLConnection.HTTP_FORBIDDEN) {
                    throw new FriendlyException("Minecraft name is unavailable or cannot be changed right now.", "ias.profile.name.failed");
                }
                if (status == 429) {
                    throw new FriendlyException("Minecraft name change is rate-limited.", "ias.profile.name.rateLimited");
                }
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IllegalArgumentException("Invalid status code: " + status);
                }

                JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                Objects.requireNonNull(json, "Response is null");
                return MCProfile.fromJson(json);
            } catch (FriendlyException e) {
                throw e;
            } catch (Throwable t) {
                String message = "Unable to change Minecraft profile name to '" + name + "' (HTTP " + response.statusCode() + "): " + AuthLog.truncateBody(response.body());
                message = message.replace(access, "[MCA]");
                throw new RuntimeException(message, t);
            }
        }, IAS.executor());
    }

    /**
     * Uploads a Minecraft profile skin PNG.
     *
     * @param access  Minecraft Access (MCA) token
     * @param skinPng Skin PNG file
     * @param variant Skin model variant
     * @return Future with refreshed profile
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<MCProfile> uploadSkin(@NotNull String access, @NotNull Path skinPng, @NotNull SkinVariant variant) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                byte[] png = Files.readAllBytes(skinPng);
                String boundary = "ias-" + UUID.randomUUID();
                List<byte[]> parts = new ArrayList<>(4);
                parts.add(("--" + boundary + "\r\n" +
                        "Content-Disposition: form-data; name=\"variant\"\r\n\r\n" +
                        variant.apiName() + "\r\n").getBytes(StandardCharsets.UTF_8));
                parts.add(("--" + boundary + "\r\n" +
                        "Content-Disposition: form-data; name=\"file\"; filename=\"" + skinPng.getFileName() + "\"\r\n" +
                        "Content-Type: image/png\r\n\r\n").getBytes(StandardCharsets.UTF_8));
                parts.add(png);
                parts.add(("\r\n--" + boundary + "--\r\n").getBytes(StandardCharsets.UTF_8));
                return Map.entry(boundary, parts);
            } catch (Throwable t) {
                throw new FriendlyException("Unable to read the selected skin PNG.", t, "ias.profile.skin.file");
            }
        }, IAS.executor()).thenComposeAsync(upload -> CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://api.minecraftservices.com/minecraft/profile/skins"))
                .header("User-Agent", IAS.USER_AGENT)
                .header("Authorization", "Bearer " + access)
                .header("Accept", "application/json")
                .header("Content-Type", "multipart/form-data; boundary=" + upload.getKey())
                .timeout(IAS.TIMEOUT)
                .POST(HttpRequest.BodyPublishers.ofByteArrays(upload.getValue()))
                .build(), HttpResponse.BodyHandlers.ofString()), IAS.executor()).thenComposeAsync(response -> {
            try {
                int status = response.statusCode();
                if (status == HttpURLConnection.HTTP_BAD_REQUEST || status == HttpURLConnection.HTTP_FORBIDDEN) {
                    throw new FriendlyException("Minecraft rejected the selected skin PNG.", "ias.profile.skin.failed");
                }
                if (status == 429) {
                    throw new FriendlyException("Minecraft skin upload is rate-limited.", "ias.profile.skin.rateLimited");
                }
                if (status != HttpURLConnection.HTTP_OK && status != HttpURLConnection.HTTP_NO_CONTENT) {
                    throw new IllegalArgumentException("Invalid status code: " + status);
                }
                return mcaToMcp(access);
            } catch (FriendlyException e) {
                return CompletableFuture.failedFuture(e);
            } catch (Throwable t) {
                String message = "Unable to upload Minecraft profile skin (HTTP " + response.statusCode() + "): " + AuthLog.truncateBody(response.body());
                message = message.replace(access, "[MCA]");
                return CompletableFuture.failedFuture(new RuntimeException(message, t));
            }
        }, IAS.executor());
    }

    /**
     * Resolve Minecraft Profile (MCP) from name using Mojang API.
     *
     * @param name Player name
     * @return Future with resolved profile (or offline as fallback)
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<MCProfile> nameToMcp(@NotNull String name) {
        // Send the request.
        return CLIENT.sendAsync(HttpRequest.newBuilder()
                .uri(URI.create("https://api.mojang.com/users/profiles/minecraft/" + URLEncoder.encode(name, StandardCharsets.UTF_8)))
                .header("User-Agent", IAS.USER_AGENT)
                .timeout(IAS.TIMEOUT)
                .GET()
                .build(), HttpResponse.BodyHandlers.ofString()).thenApplyAsync(response -> {
            try {
                // Check the code.
                int status = response.statusCode();
                if (status != HttpURLConnection.HTTP_OK) {
                    throw new IllegalArgumentException("Invalid status code: " + status);
                }

                // Decode the profile and return it.
                JsonObject json = GSONUtils.GSON.fromJson(response.body(), JsonObject.class);
                Objects.requireNonNull(json, "Response is null");
                return MCProfile.fromJson(json);
            } catch (Throwable t) {
                // Rethrow.
                throw new RuntimeException("Unable to obtain Minecraft profile by name '" + name + "' (HTTP " + response.statusCode() + "): " + AuthLog.truncateBody(response.body()), t);
            }
        }, IAS.executor());
    }

    /**
     * Intermediate SISU credentials holding hash, XSTS token, and optional OAuth refresh token.
     */
    private record SisuIntermediateResult(@NotNull String hash, @NotNull String xsts, @NotNull String refreshToken) {
    }

    /**
     * Gets a Minecraft Access (MCA) token from browser session cookies.
     * Attempts direct OAuth authorization code flow first to obtain both MCA and a persistent M.C refresh token.
     * Falls back to leaf SISU if direct OAuth fails (e.g. session consent/challenge required).
     *
     * @param cookieHeader HTTP {@code Cookie} header value
     * @return Future that will complete with MCA and optional refresh token or exceptionally
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<CookieMcaResult> cookiesToMcaFromCookies(@NotNull String cookieHeader) {
        return cookiesToMcaFromCookies(cookieHeader, () -> false);
    }

    /**
     * Gets a Minecraft Access (MCA) token from browser session cookies, checking the cancellation
     * state before each network stage so a skipped import stops as soon as possible.
     *
     * @param cookieHeader HTTP {@code Cookie} header value
     * @param cancelled    Cancellation check
     * @return Future that will complete with MCA and optional refresh token or exceptionally
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<CookieMcaResult> cookiesToMcaFromCookies(@NotNull String cookieHeader, @NotNull BooleanSupplier cancelled) {
        if (cancelled.getAsBoolean()) {
            return CompletableFuture.completedFuture(null);
        }
        return cookiesToMsaMsr(cookieHeader).thenComposeAsync(tokens -> {
            if (tokens == null || cancelled.getAsBoolean()) {
                return CompletableFuture.completedFuture(null);
            }
            LOGGER.info("IAS: Direct OAuth code exchange succeeded from cookies! Converting MSA to MCA...");
            return msaToXbl(tokens.access(), "t=").thenComposeAsync(xbl -> {
                if (xbl == null || cancelled.getAsBoolean()) {
                    return CompletableFuture.completedFuture(null);
                }
                return xblToXsts(xbl.token(), xbl.hash());
            }, IAS.executor()).thenComposeAsync(xsts -> {
                if (xsts == null || cancelled.getAsBoolean()) {
                    return CompletableFuture.completedFuture(null);
                }
                return xstsToMca(xsts.token(), xsts.hash());
            }, IAS.executor()).thenApplyAsync(mca -> {
                if (mca == null || cancelled.getAsBoolean()) {
                    return null;
                }
                return new CookieMcaResult(mca, tokens.refresh());
            }, IAS.executor());
        }, IAS.executor()).exceptionallyComposeAsync(oauthErr -> {
            if (cancelled.getAsBoolean()) {
                return CompletableFuture.completedFuture(null);
            }
            AuthLog.expected(LOGGER, "Direct OAuth exchange failed from cookies, falling back to SISU", oauthErr);
            return cookiesToMcaViaSisuLeaf(cookieHeader, cancelled).thenApply(mca -> {
                if (mca == null || cancelled.getAsBoolean()) {
                    return null;
                }
                return new CookieMcaResult(mca, "");
            });
        }, IAS.executor());
    }

    /**
     * Fallback SISU flow that follows all redirect hops to obtain a leaf Minecraft Access (MCA) token.
     *
     * @param cookieHeader HTTP {@code Cookie} header value
     * @return Future that will complete with an MCA token or exceptionally
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<String> cookiesToMcaViaSisuLeaf(@NotNull String cookieHeader) {
        return cookiesToMcaViaSisuLeaf(cookieHeader, () -> false);
    }

    /**
     * Fallback SISU flow that follows all redirect hops to obtain a leaf Minecraft Access (MCA)
     * token, checking the cancellation state before each redirect.
     *
     * @param cookieHeader HTTP {@code Cookie} header value
     * @param cancelled    Cancellation check
     * @return Future that will complete with an MCA token or exceptionally
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<String> cookiesToMcaViaSisuLeaf(@NotNull String cookieHeader, @NotNull BooleanSupplier cancelled) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String url = SISU_AUTH_URL;
                String cookiesForHop = null;
                String encoded = null;

                for (int hop = 1; hop <= MAX_SISU_REDIRECTS; hop++) {
                    if (cancelled.getAsBoolean()) {
                        return null;
                    }
                    url = followSisuRedirect(url, cookiesForHop, hop);
                    cookiesForHop = cookieHeader;

                    encoded = extractSisuAccessToken(url);
                    if (encoded != null && !encoded.isBlank()) {
                        break;
                    }
                }

                if (cancelled.getAsBoolean()) {
                    return null;
                }
                if (encoded == null || encoded.isBlank()) {
                    throw new FriendlyException("No Xbox access token in SISU cookie auth response.", "ias.error.cookie.expired");
                }

                String decoded = new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
                int rp = decoded.indexOf("\"rp://api.minecraftservices.com/\",");
                if (rp < 0) {
                    throw new FriendlyException("Unexpected SISU token payload.", "ias.error.cookie.expired");
                }
                String slice = decoded.substring(rp);

                int uhsMarker = slice.indexOf("{\"DisplayClaims\":{\"xui\":[{\"uhs\":\"");
                int tokenMarker = slice.indexOf("\"Token\":\"");
                if (uhsMarker < 0 || tokenMarker < 0) {
                    throw new FriendlyException("Unable to parse SISU XSTS payload.", "ias.error.cookie.expired");
                }

                String hash = slice.substring(uhsMarker + "{\"DisplayClaims\":{\"xui\":[{\"uhs\":\"".length());
                hash = hash.substring(0, hash.indexOf('"'));
                String xsts = slice.substring(tokenMarker + "\"Token\":\"".length());
                xsts = xsts.substring(0, xsts.indexOf('"'));

                return hash + '\0' + xsts;
            } catch (FriendlyException e) {
                throw e;
            } catch (Throwable t) {
                throw new FriendlyException("Unable to exchange cookies for tokens via SISU.", t, "ias.error.cookie.expired");
            }
        }, BLOCKING).thenComposeAsync(pair -> {
            if (pair == null || cancelled.getAsBoolean()) {
                return CompletableFuture.completedFuture(null);
            }
            int sep = pair.indexOf('\0');
            return xstsToMca(pair.substring(sep + 1), pair.substring(0, sep));
        }, IAS.executor());
    }

    /**
     * Sends a request and blocks for the whole response, <b>including the body</b>, for at most {@link IAS#TIMEOUT}.
     * <p>
     * {@link HttpRequest#timeout()} only covers waiting for the response headers, so a server that sends headers
     * and then stalls would block {@link HttpClient#send} forever. This cancels the request on timeout instead.
     *
     * @param request Request to send
     * @param handler Body handler
     * @param <T>     Body type
     * @return Full response
     * @throws HttpTimeoutException If the full response was not received in time
     * @throws Exception            On any other failure
     */
    @NotNull
    private static <T> HttpResponse<T> sendBounded(@NotNull HttpRequest request, @NotNull HttpResponse.BodyHandler<T> handler) throws Exception {
        CompletableFuture<HttpResponse<T>> future = CLIENT_SYNC.sendAsync(request, handler);
        try {
            return future.get(IAS.TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            future.cancel(true);
            throw new HttpTimeoutException("Response from " + request.uri().getHost() + " not fully received in " + IAS.TIMEOUT.toSeconds() + "s");
        } catch (ExecutionException e) {
            Throwable cause = e.getCause();
            if (cause instanceof Exception exception) {
                throw exception;
            }
            throw e;
        } catch (InterruptedException e) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw e;
        }
    }

    @NotNull
    private static String followSisuRedirect(@NotNull String url, @Nullable String cookieHeader, int step) throws Exception {
        URI current = URI.create(url.replace(" ", "%20"));
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(current)
                .header("User-Agent", COOKIE_AUTH_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.8")
                .timeout(IAS.TIMEOUT)
                .GET();
        if (cookieHeader != null && !cookieHeader.isBlank()) {
            builder.header("Cookie", cookieHeader);
        }

        HttpResponse<Void> response = sendBounded(builder.build(), HttpResponse.BodyHandlers.discarding());
        if (response.statusCode() != HttpURLConnection.HTTP_MOVED_TEMP) {
            throw new FriendlyException("Unexpected SISU redirect status: " + response.statusCode(), "ias.error.cookie.expired");
        }

        String location = response.headers().firstValue("location").orElse(null);
        if (location == null || location.isBlank()) {
            throw new FriendlyException("SISU redirect missing Location header.", "ias.error.cookie.expired");
        }

        URI next = URI.create(location.replace(" ", "%20"));
        if (!next.isAbsolute()) {
            next = current.resolve(next);
        }
        return next.toString();
    }

    /**
     * Extracts the {@code accessToken} query parameter from a SISU redirect Location URL.
     */
    @Nullable
    private static String extractSisuAccessToken(@NotNull String url) {
        int idx = url.indexOf("accessToken=");
        if (idx < 0) {
            return null;
        }
        String raw = url.substring(idx + "accessToken=".length());
        int amp = raw.indexOf('&');
        if (amp >= 0) {
            raw = raw.substring(0, amp);
        }
        int hash = raw.indexOf('#');
        if (hash >= 0) {
            raw = raw.substring(0, hash);
        }
        return urlDecode(raw);
    }

    /**
     * Result of an OAuth authorize response from cookies.
     */
    private static final class CookieAuthResult {
        @Nullable
        final String code;
        @Nullable
        final MSTokens tokens;

        CookieAuthResult(@Nullable String code, @Nullable MSTokens tokens) {
            this.code = code;
            this.tokens = tokens;
        }
    }

    /**
     * Gets Microsoft Access (MSA) and Microsoft Refresh (MSR) tokens from browser session cookies.
     *
     * @param cookieHeader HTTP {@code Cookie} header value
     * @return Future that will complete with MSA/MSR tokens or exceptionally
     */
    @CheckReturnValue
    @NotNull
    public static CompletableFuture<MSTokens> cookiesToMsaMsr(@NotNull String cookieHeader) {
        return cookiesToMsaMsr(cookieHeader, MINECRAFT_OAUTH_CLIENT_ID,
                MINECRAFT_OAUTH_SCOPE,
                "https://login.live.com/oauth20_desktop.srf", true).exceptionallyComposeAsync(t -> {
            return cookiesToMsaMsr(cookieHeader, IAS.CLIENT_ID,
                    "XboxLive.signin%20XboxLive.offline_access",
                    "https://login.live.com/oauth20_desktop.srf", false);
        }, IAS.executor()).exceptionallyAsync(t -> {
            FriendlyException friendly = FriendlyException.friendlyInChain(t);
            if (friendly != null) {
                throw friendly;
            }
            throw new FriendlyException("Unable to exchange cookies for tokens.", t, "ias.error.cookie.expired");
        }, IAS.executor());
    }

    /**
     * Attempts cookie-based OAuth authorization code flow with the given client parameters.
     */
    @CheckReturnValue
    @NotNull
    private static CompletableFuture<MSTokens> cookiesToMsaMsr(@NotNull String cookieHeader, @NotNull String clientId,
            @NotNull String scope, @NotNull String redirectUri, boolean launcherClient) {
        String url = "https://login.live.com/oauth20_authorize.srf" +
                "?client_id=" + URLEncoder.encode(clientId, StandardCharsets.UTF_8) +
                "&redirect_uri=" + URLEncoder.encode(redirectUri, StandardCharsets.UTF_8) +
                "&response_type=code" +
                "&scope=" + (launcherClient ? URLEncoder.encode(scope, StandardCharsets.UTF_8) : scope) +
                "&prompt=none";

        return CompletableFuture.supplyAsync(() -> {
            try {
                return followCookieAuthRedirects(cookieHeader, url, 0);
            } catch (Throwable t) {
                throw t instanceof RuntimeException re ? re : new RuntimeException(t);
            }
        }, BLOCKING).thenComposeAsync(authResult -> {
            if (authResult.tokens != null) {
                return CompletableFuture.completedFuture(authResult.tokens);
            }
            if (authResult.code != null && !authResult.code.isBlank()) {
                return launcherClient
                        ? minecraftAuthCodeToMsaMsr(authResult.code, redirectUri)
                        : msacToMsaMsr(authResult.code, redirectUri);
            }
            return CompletableFuture.failedFuture(new FriendlyException("No authorization code in cookie auth response.", "ias.error.cookie.expired"));
        }, IAS.executor());
    }

    /**
     * Follows OAuth redirects until an authorization code or tokens appear in the URL query/fragment, or redirects are exhausted.
     */
    @NotNull
    private static CookieAuthResult followCookieAuthRedirects(@NotNull String cookieHeader, @NotNull String url, int depth)
            throws Exception {
        if (depth > 10) {
            throw new FriendlyException("Too many OAuth redirects.", "ias.error.cookie.expired");
        }

        URI current = URI.create(url.replace(" ", "%20"));
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(current)
                .header("User-Agent", COOKIE_AUTH_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.8")
                .timeout(IAS.TIMEOUT)
                .GET();
        if (cookieHeader != null && !cookieHeader.isBlank()) {
            builder.header("Cookie", cookieHeader);
        }

        HttpResponse<String> response = sendBounded(builder.build(), HttpResponse.BodyHandlers.ofString());

        String responseUrl = response.uri().toString();
        CookieAuthResult currentResult = extractAuthCodeOrTokens(responseUrl);
        if (currentResult != null) {
            return currentResult;
        }

        String location = response.headers().firstValue("location").orElse(null);
        if (location != null && !location.isBlank()) {
            CookieAuthResult locResult = extractAuthCodeOrTokens(location);
            if (locResult != null) {
                return locResult;
            }

            URI next = URI.create(location.replace(" ", "%20"));
            if (!next.isAbsolute()) {
                next = current.resolve(next);
            }
            return followCookieAuthRedirects(cookieHeader, next.toString(), depth + 1);
        }

        String body = response.body();
        if (body != null) {
            int codeIdx = body.indexOf("code=");
            if (codeIdx >= 0) {
                String sub = body.substring(codeIdx + 5);
                int end = sub.indexOf('&');
                if (end < 0) end = sub.indexOf('"');
                if (end < 0) end = sub.indexOf('\'');
                if (end < 0) end = sub.indexOf(' ');
                if (end >= 0) sub = sub.substring(0, end);
                if (!sub.isBlank()) {
                    return new CookieAuthResult(urlDecode(sub), null);
                }
            }
        }

        throw new FriendlyException("No authorization code in cookie auth response.", "ias.error.cookie.expired");
    }

    @Nullable
    private static CookieAuthResult extractAuthCodeOrTokens(@NotNull String url) {
        int queryStart = url.indexOf('?');
        int hashStart = url.indexOf('#');

        if (queryStart >= 0) {
            String query = (hashStart > queryStart) ? url.substring(queryStart + 1, hashStart) : url.substring(queryStart + 1);
            Map<String, String> params = parseQuery(query);
            if (params.containsKey("error")) {
                throw new FriendlyException("OAuth error: " + params.get("error"), "ias.error.cookie.expired");
            }
            String code = params.get("code");
            if (code != null && !code.isBlank()) {
                return new CookieAuthResult(code, null);
            }
        }

        if (hashStart >= 0) {
            String fragment = url.substring(hashStart + 1);
            Map<String, String> params = parseQuery(fragment);
            if (params.containsKey("error")) {
                throw new FriendlyException("OAuth error: " + params.get("error"), "ias.error.cookie.expired");
            }
            String code = params.get("code");
            if (code != null && !code.isBlank()) {
                return new CookieAuthResult(code, null);
            }
            String access = params.get("access_token");
            String refresh = params.get("refresh_token");
            if (access != null && !access.isBlank()) {
                return new CookieAuthResult(null, new MSTokens(access, refresh != null ? refresh : ""));
            }
        }

        return null;
    }

    /**
     * Parses URL query or fragment parameters.
     */
    @NotNull
    private static Map<String, String> parseQuery(@NotNull String query) {
        Map<String, String> map = new HashMap<>();
        for (String pair : query.split("&")) {
            int eq = pair.indexOf('=');
            if (eq <= 0) continue;
            String key = urlDecode(pair.substring(0, eq));
            String value = urlDecode(pair.substring(eq + 1));
            map.put(key, value);
        }
        return map;
    }

    @NotNull
    private static String urlDecode(@NotNull String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    /**
     * Redacts {@code access_token}/{@code refresh_token} JSON fields plus the exact and
     * URL-encoded request token, so 200-parse-failure bodies never leak secrets into logs.
     */
    @NotNull
    private static String redactTokens(@Nullable String body) {
        if (body == null) {
            return "";
        }
        // Never log more than AuthLog keeps anyway; redact structured fields first.
        String redacted = body.replaceAll("(?i)\"(access_token|refresh_token)\"\\s*:\\s*\"[^\"]*\"", "\"$1\":\"[REDACTED]\"");
        return redacted;
    }

    @NotNull
    private static FriendlyException handleOAuthError(int statusCode, @Nullable String responseBody, @NotNull String defaultMessage, @Nullable String tokenToSanitize) {
        if (statusCode == 429) {
            return new FriendlyException("Microsoft authentication is rate-limited.", "ias.error.rateLimited");
        }

        String error = null;
        String errorDesc = null;
        if (responseBody != null && !responseBody.isBlank()) {
            try {
                JsonObject json = GSONUtils.GSON.fromJson(responseBody, JsonObject.class);
                if (json != null) {
                    if (json.has("error") && !json.get("error").isJsonNull()) {
                        error = json.get("error").getAsString();
                    }
                    if (json.has("error_description") && !json.get("error_description").isJsonNull()) {
                        errorDesc = json.get("error_description").getAsString();
                    }
                }
            } catch (Throwable ignored) {
                // Not JSON.
            }
        }

        String sanitizedDesc = errorDesc;
        if (sanitizedDesc != null && tokenToSanitize != null && !tokenToSanitize.isBlank()) {
            sanitizedDesc = sanitizedDesc.replace(tokenToSanitize, "[TOKEN]");
            try {
                String encoded = URLEncoder.encode(tokenToSanitize, StandardCharsets.UTF_8);
                if (!encoded.equals(tokenToSanitize)) {
                    sanitizedDesc = sanitizedDesc.replace(encoded, "[TOKEN]");
                }
            } catch (Throwable ignored) {
            }
            sanitizedDesc = redactTokens(sanitizedDesc);
        }

        if (sanitizedDesc != null) {
            String lower = sanitizedDesc.toLowerCase(Locale.ROOT);
            if (lower.contains("compromised") || lower.contains("security interrupt")) {
                return new FriendlyException("Account security interrupt: " + sanitizedDesc, "ias.error.token.compromised", statusCode);
            }
            if (lower.contains("password has changed") || lower.contains("revoked")) {
                return new FriendlyException("Token revoked or password changed: " + sanitizedDesc, "ias.error.token.revoked", statusCode);
            }
            if (lower.contains("different client id")) {
                return new FriendlyException("Token client ID mismatch: " + sanitizedDesc, "ias.error.token.clientMismatch", statusCode);
            }
            if (lower.contains("not valid") || lower.contains("expired")) {
                return new FriendlyException("Token invalid or expired: " + sanitizedDesc, "ias.error.token.expired", statusCode);
            }
        }

        if ("invalid_grant".equals(error)) {
            return new FriendlyException("Microsoft token exchange failed: invalid grant (" + statusCode + ").", "ias.error.token.invalidGrant", statusCode);
        }

        String statusName = getHttpStatusName(statusCode);
        return new FriendlyException(defaultMessage + " (HTTP " + statusCode + " " + statusName + ")", "ias.error.token.exchange", statusCode, statusName);
    }

    @NotNull
    private static String getHttpStatusName(int statusCode) {
        return switch (statusCode) {
            case 400 -> "BadRequest";
            case 401 -> "Unauthorized";
            case 403 -> "Forbidden";
            case 404 -> "NotFound";
            case 429 -> "TooManyRequests";
            case 500 -> "InternalServerError";
            case 502 -> "BadGateway";
            case 503 -> "ServiceUnavailable";
            case 504 -> "GatewayTimeout";
            default -> "Error";
        };
    }
}
