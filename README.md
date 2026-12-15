# SK Launch

Two tools for running the **SK** Minecraft server:

1. **`sk-launcher`** — a standalone JavaFX launcher. Players sign in with
   Microsoft, the launcher reads `modpack.json`, downloads everything
   (Minecraft client, Fabric loader, mods), and launches the game.
2. **`sk-mod-installer`** — a CLI tool for players who already use another
   launcher (vanilla, CurseForge, Modrinth). It detects their installation,
   resolves the same mod list, and drops the JARs into the right `mods/`
   folder. **Lunar and Badlion are detected but not compatible** — they're
   utility clients with no Fabric/Forge mod loader.

Both tools read the same `modpack.json`, so updating the server's mod list
is a one-file change.

---

## Project layout

```
SK-Launch/
├── pom.xml                 # Maven parent (Java 17, JavaFX 21)
├── modpack.json            # Source of truth — edit this to update mods
├── shared/                 # Manifest parser + Modrinth API client
│   └── src/main/java/com/sk/shared/
├── launcher/               # Custom JavaFX launcher
│   └── src/main/java/com/sk/launcher/
└── installer/              # CLI mod installer
    └── src/main/java/com/sk/installer/
```

---

## Build

**Installer** (CLI, no GUI — fat JAR works fine):

```sh
mvn -pl installer -am clean package
java -jar installer/target/sk-mod-installer.jar
```

**Launcher** (JavaFX app — JavaFX has native binaries and can't be shaded
into a single fat JAR, so the build is split across two ways):

- *Development* (recommended for trying it out):

  ```sh
  mvn -pl launcher -am clean package javafx:run
  ```

- *Single-JAR distribution* (you still need to provide JavaFX at runtime):

  ```sh
  mvn -pl launcher -am clean package
  ```

  Then run with the JavaFX SDK on the module path:
  ```sh
  java --module-path launcher/target/sk-launcher.jar:/path/to/javafx-sdk-21/lib \
       --add-modules javafx.controls,javafx.fxml \
       -cp launcher/target/sk-launcher.jar \
       com.sk.launcher.ui.LauncherApp
  ```

- *Native installer* (MSI / DMG / DEB with bundled JRE — best for end users):

  ```sh
  mvn -pl launcher -am clean package
  mvn -pl launcher org.panteleyev:jpackage-maven-plugin:jpackage
  ```

  Requires `jpackage` on `PATH` (ships with the JDK 16+). The output lands
  in `launcher/target/dist/`.

---

## One-time setup for the launcher (server admin / developer)

Microsoft requires every launcher to identify itself with an Azure app
registration. You must register your own and put the client id in the
launcher's config. Without this the "Sign in with Microsoft" button fails.

1. Go to https://portal.azure.com → **Azure Active Directory** →
   **App registrations** → **New registration**.
2. Name: anything (e.g. `SK Launcher`).
3. Supported account types: **Personal Microsoft accounts only**.
4. Redirect URI: type **Mobile and desktop applications**, value
   `http://localhost:8731` (must match the port in `MicrosoftAuth.java`).
5. After creation, copy the **Application (client) ID**.
6. On the API permissions page, make sure `XboxLive.signin` and
   `offline_access` delegated permissions are granted (they usually are by
   default).

The first time a player runs the launcher, click **Settings** and paste
the client id there.

---

## Launcher: player workflow

1. `java -jar launcher/target/sk-launcher.jar`
2. **Settings** → paste the Azure client id (admin gives it to players),
   the manifest URL (or local path), the game directory, and JVM args.
3. **Sign in with Microsoft** → browser opens → log in → tab closes.
4. **Play** → the launcher downloads the client, Fabric, all mods, then
   launches the game. Re-clicking Play is fast: everything is skipped if
   already present.

The token is cached in `~/.sk-launch/token.json` and reused on next launch.

---

## Installer: player workflow

```sh
java -jar installer/target/sk-mod-installer.jar --manifest modpack.json
```

Output:

```
SK Mod Installer
  Inject server-required mods into your existing launcher.

> Detected installations:
   1. [OK]  CURSEFORGE   CurseForge: MySurvival (1.20.1)
   2. [OK]  MODRINTH    Modrinth: SK_Test (1.20.1)
   3. [WARN] LUNAR       Lunar Client (no Fabric mod folder)
   4. [WARN] BADLION     Badlion Client (no Fabric mod folder)

Select target(s) (comma-separated, or 'all'):
  1. CurseForge: MySurvival (1.20.1)
  2. Modrinth: SK_Test (1.20.1)
> all
```

Useful flags:

| Flag                 | Purpose                                                   |
|----------------------|-----------------------------------------------------------|
| `--manifest <file>`  | Local `modpack.json` (default: `./modpack.json`)          |
| `--manifest-url <u>` | Remote manifest (e.g. hosted on your web server)          |
| `--all`              | Inject into every compatible installation, non-interactive |
| `--list`             | Just print detected installations and exit                |
| `--staging <dir>`    | Where to cache downloaded JARs (default: `%TEMP%/sk-mod-staging`) |

---

## `modpack.json` schema

```json
{
  "name": "SK Survival",
  "minecraftVersion": "1.20.1",
  "fabricLoader": "0.15.11",
  "serverAddress": "play.sk.example.com",
  "mods": [
    {
      "name": "Fabric API",
      "slug": "P7dR8mSH",
      "source": "modrinth",
      "required": true
    }
  ]
}
```

- **`slug`** — the Modrinth project id or slug (the part of the URL).
  Find it by opening the mod's Modrinth page and copying the last URL
  segment, e.g. `https://modrinth.com/mod/fabric-api` → `fabric-api`.
- **`source: "modrinth"`** — resolved via the public Modrinth v2 API.
- **`source: "url"`** — uses the `url` field directly (for self-hosted
  JARs).
- **`source: "curseforge"`** — *not implemented*: CurseForge requires
  an API key. Either upload your JARs and use `source: "url"`, or add a
  Modrinth slug for the same mod.
- **`required: false`** — optional mods (e.g. client QoL).

The version-pinned download URL is fetched fresh each run, so when Modrinth
updates a mod to a newer compatible version, your launcher picks it up
automatically.

---

## What gets installed (launcher)

After a first "Play" click, the structure under your `gameDir` looks like:

```
gameDir/
├── assets/        # Minecraft asset index + downloaded textures/sounds
├── libraries/     # all libraries, native JARs (extracted on demand), Fabric JARs
├── mods/          # every mod from modpack.json
└── versions/<mc>/
    ├── <mc>.json
    ├── <mc>.jar
    └── natives/   # extracted native libs (LWJGL, etc.)
```

---

## Limitations

- **Lunar / Badlion**: utility clients. Fabric/Forge mods cannot be loaded
  by them. The installer detects them and warns; if a player wants to use
  mods, point them at the SK launcher or to a normal Fabric install in
  CurseForge/Modrinth.
- **CurseForge source**: not implemented (requires an API key). Use
  Modrinth slugs, or upload your own JARs and use `source: "url"`.
- **Mac/Linux native handling**: works, but the launcher assumes the
  Fabric loader version in `modpack.json` matches `minecraftVersion`. If
  Mojang releases a new MC version, bump the manifest before players click
  Play.
- **Offline-mode accounts**: not supported (Microsoft auth is required by
  modern Minecraft for online play).
