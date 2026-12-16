# Before you can use this project

Work through this top to bottom. Nothing exotic — about 30 minutes if you
already have Java installed.

## 1. Install Java 17+ and Maven (one-time)

Open PowerShell and run:

```powershell
winget install --id EclipseAdoptium.Temurin.21.JDK -e --source winget
winget install --id Apache.Maven -e --source winget
```

Close PowerShell and reopen it so the new `PATH` takes effect. Verify:

```powershell
java -version
mvn -version
```

You should see version 17 or 21 for Java, and 3.8+ for Maven. **Do not
skip this step** — the build scripts below assume both are on `PATH`.

## 2. Get two things you'll need to plug into the build script

| What | Where | What it looks like |
|---|---|---|
| **Azure client id** | https://portal.azure.com → Microsoft Entra ID → App registrations → New registration (full steps in README.md) | `a1b2c3d4-e5f6-7890-abcd-ef1234567890` (a UUID) |
| **Manifest URL** | GitHub raw URL to your `modpack.json` | `https://raw.githubusercontent.com/you/sk-config/main/modpack.json` |

For the Azure app, the redirect URI must be exactly:
`http://localhost:8731` (type: Mobile and desktop applications).

If you don't have a public manifest URL yet, you can point the build at a
local file later — but for the `.msi` to ship, the URL must be reachable
by your players' machines.

## 3. Build the installers

From the project root, run:

```powershell
.\build-installers.bat "a1b2c3d4-e5f6-7890-abcd-ef1234567890" "https://raw.githubusercontent.com/you/sk-config/main/modpack.json"
```

(or `bash build-installers.sh "..." "..."` on Linux/Mac.)

This takes a few minutes the first time (downloads Maven dependencies).
It produces:

- `launcher\target\dist\SK Launch-1.0.0.msi`
- `installer\target\dist\SK Mod Installer-1.0.0.msi`

Upload both to wherever your players download from (Discord, website,
Google Drive, etc.).

## 4. Test it yourself before distributing

```powershell
.\start.bat launcher     # opens the launcher dev window
.\start.bat installer    # opens the installer dev window
```

The installer dev build needs no Microsoft account. Try it first — drop
the `modpack.json` next to the repo root, launch the installer window,
tick a launcher, click Install. You should see mods get downloaded and
copied.

The launcher dev build needs the Azure client id baked in, so test with:

```powershell
mvn -pl launcher -am javafx:run -Dsk.azure.clientId="a1b2c3d4-e5f6-7890-abcd-ef1234567890" -Dsk.manifest.url="https://raw.githubusercontent.com/you/sk-config/main/modpack.json"
```

## That's it

You're done. Hand the two `.msi` files to your players. They double-click,
install, log in once, and play. When you change the mod list, just push
`modpack.json` to your repo — every player's next launch pulls the new
mods automatically. You only need to rebuild the `.msi` files if the
Azure client id changes (rare).
