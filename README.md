# SK Launch

Two single-click tools for the **SK** Minecraft server. Designed for players
who have never installed a mod in their life.

- **`SK Launch`** — a custom launcher. Double-click → sign in → play.
- **`SK Mod Installer`** — for players who already use another launcher
  (CurseForge, Modrinth, vanilla). Double-click → tick a box → done.

Both tools read the same `modpack.json`, which you (the admin) host on a URL.
Update the mod list once → every player's next launch picks it up.

---

## Quick start

New here? **[Open CHECKLIST.md](CHECKLIST.md)** — it walks through
installing Java + Maven, getting your Azure client id, and running the
build script step by step.

The two scripts at the repo root do everything:

| Script | What it does |
|---|---|
| `start.bat launcher` / `start.sh launcher` | Run the launcher dev window (no `.msi`) |
| `start.bat installer` / `start.sh installer` | Run the mod installer dev window |
| `build-installers.bat "<client_id>" "<manifest_url>"` / `.sh` | Build the two `.msi` installers for distribution |

---

## What players experience

**Launcher:**
1. Download `SK-Launch-Setup.msi` from your server's website.
2. Double-click it → Next → Next → Install. (Windows installer wizard.)
3. Launch "SK Launch" from the Start menu.
4. Click "Sign in with Microsoft" → log in once in the browser.
5. Click "Play". First launch takes a few minutes (downloads MC + mods);
   every launch after that is ~5 seconds.

**Mod installer:**
1. Download `SK-Mod-Installer-Setup.msi` from your server's website.
2. Double-click it → Install.
3. Launch "SK Mod Installer" from the Start menu.
4. Window shows checkboxes for every Minecraft launcher detected on the
   computer. Tick the ones the player wants mods in.
5. Click "Install mods". Progress bar fills. Window says "Done!" when finished.

The player never sees the words "Azure", "Maven", "Java", "terminal", or
"manifest". The Microsoft sign-in is the only jargon they encounter, and
it's the same Microsoft sign-in they use for Minecraft itself.

---

## What you (the admin) do once

### 1. Register a Microsoft Azure app (5 minutes, one time)

Microsoft requires every Minecraft launcher to identify itself with an Azure
app registration. The player never sees this — you do it once and bake the
result into the launcher.

1. Go to https://portal.azure.com → **Microsoft Entra ID** → **App registrations** → **New registration**.
2. Name: `SK Launcher` (anything).
3. Supported account types: **Personal Microsoft accounts only**.
4. Redirect URI: type **Mobile and desktop applications**, value
   `http://localhost:8731`. Must match exactly.
5. After creation, copy the **Application (client) ID**. Looks like
   `a1b2c3d4-e5f6-7890-abcd-ef1234567890`.

### 2. Host your `modpack.json` somewhere

GitHub is easiest — push it to a repo and use the raw URL, e.g.
`https://raw.githubusercontent.com/YOUR-ORG/sk-config/main/modpack.json`.
Update the file whenever you add/remove mods.

### 3. Build the two installers

```sh
mvn clean package
mvn -pl launcher   org.panteleyev:jpackage-maven-plugin:jpackage
mvn -pl installer  org.panteleyev:jpackage-maven-plugin:jpackage
```

Override your Azure client id and manifest URL like this (no edits to any
file needed):

```sh
mvn -B clean package \
    -Dsk.azure.clientId="a1b2c3d4-e5f6-7890-abcd-ef1234567890" \
    -Dsk.manifest.url="https://raw.githubusercontent.com/YOUR-ORG/sk-config/main/modpack.json"

mvn -B -pl launcher  org.panteleyev:jpackage-maven-plugin:jpackage \
    -Dsk.azure.clientId="a1b2c3d4-e5f6-7890-abcd-ef1234567890"

mvn -B -pl installer org.panteleyev:jpackage-maven-plugin:jpackage \
    -Dsk.manifest.url="https://raw.githubusercontent.com/YOUR-ORG/sk-config/main/modpack.json"
```

Output lands in:
- `launcher/target/dist/SK Launch-1.0.0.msi`
- `installer/target/dist/SK Mod Installer-1.0.0.msi`

Upload both to your server's website.

### 4. Update mods

Edit `modpack.json` (in your git repo), push. Every player's next launch
auto-downloads the new mods. They never have to re-install anything.

---

## Project layout

```
SK-Launch/
├── pom.xml                  # Maven parent — version + Azure/manifest URLs here
├── modpack.json             # the mod list
├── shared/                  # manifest schema + Modrinth v2 client
├── launcher/                # custom JavaFX launcher
└── installer/               # JavaFX mod installer
```

To change the default Azure client id or manifest URL, edit the
`<properties>` block in `launcher/pom.xml` and `installer/pom.xml`. They
default to placeholder values so a fresh clone builds without errors but
won't actually log in until you supply real values via `-D`.

---

## Development builds (without the .msi)

For testing during development you can run the apps directly:

```sh
mvn -pl launcher  -am javafx:run
mvn -pl installer -am javafx:run
```

No `.msi` is produced — this just launches the JavaFX window for quick
iteration. You'll need to override the manifest URL and (for the launcher)
the Azure client id with `-D`:

```sh
mvn -pl launcher -am javafx:run \
    -Dsk.azure.clientId="a1b2c3d4-e5f6-7890-abcd-ef1234567890"
```

---

## `modpack.json` schema

```json
{
  "name": "SK Survival",
  "minecraftVersion": "1.20.1",
  "fabricLoader": "0.15.11",
  "serverAddress": "play.sk.example.com",
  "mods": [
    { "name": "Fabric API", "slug": "P7dR8mSH", "source": "modrinth", "required": true }
  ]
}
```

- **`slug`** — Modrinth project id or URL slug. Find by opening the mod's
  page on https://modrinth.com — the slug is the last part of the URL.
- **`source: "modrinth"`** — auto-fetches the latest matching version from
  Modrinth's public API.
- **`source: "url"`** — direct download link (for self-hosted JARs).
- **`source: "curseforge"`** — not implemented (would need an API key).
- **`required: false`** — optional mods (e.g. client QoL).

---

## Limitations

- **Lunar / Badlion** are utility clients with no Fabric mod loader. The
  installer detects them but greys them out — players using those clients
  must use the SK Launch launcher or a normal CurseForge/Modrinth Fabric
  profile.
- **CurseForge source** for mods isn't supported (requires an API key).
  Use a Modrinth slug, or self-host with `source: "url"`.
- The launcher uses Microsoft OAuth, which means each player needs a
  Microsoft / Minecraft account. There's no workaround for online play —
  this is a Mojang requirement.

---

## Requirements

- JDK 17 or later (Temurin recommended: `winget install EclipseAdoptium.Temurin.21.JDK`)
- Maven 3.8+ (`winget install Apache.Maven`)
- For the `.msi` build, `jpackage` ships with the JDK and is on `PATH`
  after install — no extra dependency.
