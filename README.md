<img src="ias.png" alt="Account Switcher with Cookies Icon" width=128 height=128/>

# Account Switcher with Cookies (Forge / Fabric / Lunar / Localts)

**English** | [简体中文](README.zh-CN.md)

[![Release](https://img.shields.io/github/v/release/naczo5/Account-Switcher-with-Cookies?include_prereleases&color=238636&logo=github)](https://github.com/naczo5/Account-Switcher-with-Cookies/releases)
[![Downloads](https://img.shields.io/github/downloads/naczo5/Account-Switcher-with-Cookies/total?color=1f6feb&logo=github)](https://github.com/naczo5/Account-Switcher-with-Cookies/releases)
[![Stars](https://img.shields.io/github/stars/naczo5/Account-Switcher-with-Cookies?color=e3b341&logo=github)](https://github.com/naczo5/Account-Switcher-with-Cookies/stargazers)
[![Visitors](https://hits.sh/github.com/naczo5/Account-Switcher-with-Cookies.svg?label=views&color=263759)](https://github.com/naczo5/Account-Switcher-with-Cookies)
[![License: LGPL v3](https://img.shields.io/badge/License-LGPL_v3-blue.svg)](LICENSE)
[![Minecraft](https://img.shields.io/badge/Minecraft-1.8.9%20%7C%201.21.11%20%7C%2026.2%20%7C%2026.3%20%7C%2026.4.1-brightgreen)](#supported-versions)

A fork of [In-Game Account Switcher](https://github.com/The-Fireplace-Minecraft-Mods/In-Game-Account-Switcher) with support for **Forge**, **Fabric**, **Lunar Fabric**, and **Localts** cookie alt files. Switch Minecraft accounts in-game without restarting, and add Microsoft accounts by importing cookie files exported from Localts or standard Netscape cookie dumps.

## What this fork adds

- **Localts Store** — connect with your Localts API key to view your balance and orders, buy alts in-game with credits, and import delivered accounts without leaving Minecraft.
- **RaveAlts** — browse live stock per account type (even without an API key), connect with your RaveAlts API key to view credits, purchase 1–10 accounts in-game with real-time prechecking, auto-refunds, and `validating` order polling, browse purchase history, look up 24h cached extended account data, and import delivered cookies/tokens directly into IAS.
- **Account Providers** — a unified providers hub on Fabric, 1.8.9 Forge, and 1.8.9 Ornithe / OneClient for Localts, RaveAlts, and future marketplaces.
- **Localts import** — single-line `M.C…` Microsoft refresh tokens (Localts export format) are detected and exchanged for a full Minecraft session.
- **Netscape cookie import** — tab-separated browser cookie exports with `__Host-MSAAUTH` / `__Host-MSAAUTHP` still work via Xbox SISU.
- **Checker dump import** — one `.txt` with many `Source:` / Netscape / `--------` blocks becomes one account per block. Dead alts fail individually.
- **Bulk Import** — drag and drop cookie/token files onto the account manager, or drop files in `.minecraft/config/cookieias/import` and import them with one click.
- **Live session swap** — logging into a cookie alt actually becomes that account.
- **HttpOnly Netscape cookies** — `#HttpOnly_` lines are kept (`__Host-MSAAUTH`, `MSPAuth`, `WLSSID`, …).
- **Token login** — import Minecraft access tokens from files or paste.
- **Multi-file cookie import** — the file picker can select several alt files at once.
- **Lunar Client support** — keyboard shortcut (`O` by default) and Mod Menu entry work on Lunar's custom main menu where the vanilla title button does not appear.
- **Direct Play bypass buttons** — Singleplayer world list and Multiplayer direct-connect (server IP) shortcuts on the account switcher screen, to bypass Lunar's account-check gate.
- **No encryption prompt on cookie import** — cookie imports skip the Crypt selection screen and are stored unencrypted.

## Supported versions

| Minecraft | Loader | Build (PowerShell) | Output jar |
|-----------|--------|-------------------|------------|
| **26.4.1** | Fabric / Lunar Fabric | `.\gradlew.bat :26.4.1-fabric:jar` | `build\libs\CookieIAS-*+26.4.1-fabric.jar` |
| **26.3** | Fabric / Lunar Fabric | `.\gradlew.bat :26.3-fabric:jar` | `build\libs\CookieIAS-*+26.3-fabric.jar` |
| **26.2** | Fabric / Lunar Fabric | `.\gradlew.bat :26.2-fabric:jar` | `build\libs\CookieIAS-*+26.2-fabric.jar` |
| **1.21.11** | Fabric / Lunar Fabric | `.\gradlew.bat :1.21.11-fabric:remapJar` | `build\libs\CookieIAS-*+1.21.11-fabric.jar` |
| **1.8.9** | Forge | `cd forge-1.8; .\gradlew.bat build` (requires **JDK 8**) | `forge-1.8\build\libs\CookieIAS-3.5.4+1.8.9-forge.jar` |
| **1.8.9** | OneClient / Ornithe (Fabric) | `cd ornithe-1.8; .\gradlew.bat build` (requires **JDK 21**) | `ornithe-1.8\build\libs\CookieIAS-3.5.4+1.8.9-oneclient.jar` |

If you need cookie alts on Lunar Client 1.8.9,
check out my injectable tool here https://github.com/naczo5/lunar-cookies

## Dependencies

**Fabric (Lunar):** [Fabric API](https://modrinth.com/mod/fabric-api) (required), [Mod Menu](https://modrinth.com/mod/modmenu) (recommended)

**Ornithe 1.8.9:** Fabric Loader on **OrnitheMC** — no separate API mod needed on **Polyfrost OneClient 1.8.9**, which bundles **OSL**. On a plain Ornithe 1.8.9 instance, add **OSL** for mod assets.

## Install

### 1.8.9 (Forge)

1. Install Forge for **1.8.9**.
2. Copy `forge-1.8\build\libs\CookieIAS-3.5.4+1.8.9-forge.jar` into the instance's **mods** folder.
3. Open the account switcher from its title-screen button or press **`O`**.

### 1.8.9 (Ornithe Fabric / OneClient)

1. Use **Polyfrost OneClient 1.8.9** or an **Ornithe 1.8.9** Fabric instance.
2. Copy `ornithe-1.8\build\libs\CookieIAS-3.5.4+1.8.9-oneclient.jar` into the instance's **mods** folder.
3. Open the account switcher from its title-screen button or press **`O`**.

### 26.4.1 / 26.3 / 26.2 / 1.21.11 (Fabric or Lunar Fabric)

1. Use a **Fabric** or Lunar **Fabric** profile matching one of the supported versions above.
2. Copy the matching jar from `build\libs\` into the profile **mods** folder, or install via the Lunar launcher mod browser.
3. Ensure **Fabric API** is present for that Minecraft version.

See [docs/LUNAR.md](docs/LUNAR.md) for Lunar Fabric setup and troubleshooting.

## Import a Localts or cookie alt file

1. Open the account switcher — press **`O`** (default keybind, changeable under **Controls → In-Game Account Switcher**) on the main menu, or open **Mod Menu → In-Game Account Switcher**.
2. **Add** → **Import Cookie**, or drag and drop one or more `.txt`, `.json`, `.cookies`, or `.cookie` files (or a folder) anywhere on the account manager to import them immediately.
3. In the import screen, choose how to supply the file:
   - **File Path** — path to your `.txt` alt file, e.g. `C:\alts\myaccount.txt`, or click **...** to open the OS file picker (multiple files are allowed)
   - **Paste** — paste the full cookie file into the multi-line text box, or leave it empty and click **Import** to use the clipboard

If import fails, check `latest.log` in your instance folder and search for `IAS/Cookie`.

### Supported file formats

| Format | What it looks like | Notes |
|--------|-------------------|-------|
| **Localts** | One line starting with `M.C`, often ending in `MsaArtifacts` | Primary format this fork targets |
| **Netscape** | Tab-separated lines with `.login.live.com` domains | Full browser cookie jar |
| **Cookie header** | Semicolon-separated `name=value` pairs on one or more lines | Pasted from devtools |

Place personal alt files in a local `cookies/` folder (gitignored) — **never** commit them.

## FAQ

**Q:** The mod button doesn't show on the main menu.
**A:** Press **`O`** or use Mod Menu (Fabric profiles). On 1.8.9, use the title-screen button or **`O`**.

**Q:** Cookie import says expired or invalid.  
**A:** Localts tokens and session cookies expire or get revoked. Export a fresh alt from Localts and import again.

**Q:** Will Check Hypixel IP-ban my main?  
**A:** Banned **no-rank** accounts can IP-ban the connecting IP. By default the checker will **not** join unranked/unknown-rank alts from your machine. Ranked (VIP+) alts still do a local join. To check no-rank alts, use a proxy in `config/cookieias/ias.json`:

```json
"hypixelCheckProxy": "",
"liquidProxyHost": "",
"liquidProxyPort": 1080,
"liquidProxyUsername": "",
"liquidProxyPassword": "",
"liquidProxyType": "socks5",
"liquidProxyRoute": "",
"hypixelApiKey": ""
```

`hypixelCheckProxy` is a generic SOCKS5 or HTTP proxy (`socks5://user:pass@host:1080`). The `liquidProxy*` fields are optional LiquidProxy credentials. `hypixelApiKey` is optional and only used to read package rank before joining. If Hypixel returns an IP/network block, remaining accounts are not joined.

**Q:** Can I use normal Microsoft login instead of cookies?  
**A:** Yes. **Add → Microsoft** still works and lets you choose password or hardware encryption.

**Q:** Where is this fork hosted?  
**A:** [GitHub — naczo5/Account-Switcher-with-Cookies](https://github.com/naczo5/Account-Switcher-with-Cookies). Upstream IAS: [Modrinth](https://modrinth.com/mod/in-game-account-switcher), [CurseForge](https://www.curseforge.com/minecraft/mc-mods/in-game-account-switcher).

**Q:** Is this mod open source?  
**A:** Yes, under [GNU LGPLv3](LICENSE), same as upstream IAS.

## Security & Network Transparency

Account switchers and cookie/token importers use APIs that automated RAT scanners and AI code checks frequently flag as false positives. Every sensitive pattern in this repository is open source and exists solely for local account switching:

### Network endpoints contacted

This mod **never** sends tokens, cookies, credentials, hardware IDs, or files to any developer server, Discord webhook, or analytics endpoint. Network requests only go to:

| Destination | Purpose | When it runs |
|---|---|---|
| `login.live.com`, `login.microsoftonline.com`, `sisu.xboxlive.com`, `user.auth.xboxlive.com`, `xsts.auth.xboxlive.com`, `api.minecraftservices.com` | Standard Microsoft / Xbox / Minecraft authentication and profile updates | Only when you add, refresh, import, or manage an account |
| `sessionserver.mojang.com`, `api.mojang.com`, `namemc.com` / `minotar.net` (1.8.9) | Session join for Hypixel ban check, UUID/profile lookup, and skin previews | Only when opening the account list, refreshing profiles, or running a Hypixel check |
| `localts.store` | Localts marketplace API (balance, products, orders, purchases) | Only when you enter a Localts API key and use the Localts Store screen |
| `ravealts.com` | RaveAlts Alts API (live stock, key credits, purchases, order history, 24h cached account data) | Only when you browse stock or configure a RaveAlts API key and use the RaveAlts screen |
| `mc.hypixel.net`, `api.hypixel.net` (plus your configured SOCKS5/HTTP proxy or LiquidProxy route) | Optional Hypixel rank lookup and protocol-47 ban check | Only when you explicitly run a Hypixel check |
| `raw.githubusercontent.com/The-Fireplace-Minecraft-Mods/In-Game-Account-Switcher/main/.ias/disabled_v1` | Upstream IAS remote disable check for critically broken releases | Hourly background check (disable with `-Dias.skipDisableScanning=true`) |

### Why automated tools may flag specific files

- **Session / `User` access (`MinecraftAccessor`, 1.8.9 `MR`)**: Modifies Minecraft's in-memory `User`/`Session` fields so you can switch accounts without restarting the game. Stealers read the same field, which triggers heuristic scanners.
- **Child JVM process (`CookieFileDialogs` + `FilePickerMain`)**: Uses `ProcessBuilder` (`java`/`javaw`) to run the standalone JDK-only `FilePickerMain` class. This is required because Minecraft/LWJGL can lock the main JVM into AWT headless mode, which prevents the OS file dialog from opening otherwise.
- **System info & hidden `.iasp`/`.iasx` files (`HardwareCrypt`, 1.8.9 `Standards`)**: Upstream IAS local encryption reads environment variables, system properties, and local network MAC addresses solely to derive a machine-local AES key so saved Microsoft accounts aren't stored in plaintext on disk. Nothing is transmitted over the network. On 1.8.9, `.iasp` stores the local AES key file with the Windows hidden attribute.
- **Cookie & token parsing (`CookieAuth`, `MSAuth`, `CookieParser`, `TokenImporter`)**: Only parses files/text you explicitly drop, browse, or paste, and sends the resulting auth requests directly to Microsoft/Xbox/Minecraft endpoints (using a standard browser `User-Agent` where SISU requires browser parity). As noted above, cookie imports use `DummyCrypt` (unencrypted local storage) unless you use standard Microsoft login.

## Building

```powershell
# 26.4.1 Fabric / Lunar Fabric
$env:GRADLE_OPTS = "-Dru.vidtu.ias.only=26.4.1-fabric"
.\gradlew.bat :26.4.1-fabric:jar

# 26.3 Fabric / Lunar Fabric
$env:GRADLE_OPTS = "-Dru.vidtu.ias.only=26.3-fabric"
.\gradlew.bat :26.3-fabric:jar

# 26.2 Fabric / Lunar Fabric
$env:GRADLE_OPTS = "-Dru.vidtu.ias.only=26.2-fabric"
.\gradlew.bat :26.2-fabric:jar

# 1.21.11 Fabric
$env:GRADLE_OPTS = "-Dru.vidtu.ias.only=1.21.11-fabric"
.\gradlew.bat :1.21.11-fabric:remapJar

# 1.8.9 Forge (standalone module — requires JDK 8)
cd forge-1.8
.\gradlew.bat build
cd ..

# 1.8.9 Ornithe / Fabric / OneClient (standalone module — requires JDK 21)
cd ornithe-1.8
.\gradlew.bat build
cd ..
```

Built jars appear in `build\libs\`, or in the standalone module's `build\libs\` for 1.8.9.

## Credits

- Originally by **VidTu**, **The_Fireplace**, and IAS contributors.
- Cookie authentication fork, Localts integration, Hypixel checks, and 1.8.9 Forge backports by **naczo5**.
- Checker-dump import, live session swap, Hypixel IP-ban protection, and optional LiquidProxy by [**antlmao1337**](https://github.com/antlmao1337/Account-Switcher-with-Cookies).
- Profile management, skin updating, and multi-file selection features by [**Articuling / xCheezie**](https://github.com/xCheezie).
- Hypixel ban-check logic adapted from [mcchecker](https://github.com/cooldood-dev/mcchecker) by cooldood-dev.

Microsoft authentication flow references: [minecraft.wiki/Microsoft_authentication](https://minecraft.wiki/Microsoft_authentication).
