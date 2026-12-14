# Creating a release

Releases are built by GitHub Actions (`.github/workflows/release.yml`). Each release contains `Signalo-x.y.z.apk` and its SHA-256 checksum.

## Steps

1. Bump the version in `app/build.gradle.kts`:
   - `versionCode` must be **higher** than in the previous release, otherwise Android rejects the update.
   - `versionName` is the displayed version, e.g. `1.1.0`.
2. In `CHANGELOG.md`, rename `## [Unreleased]` to `## [1.1.0] - YYYY-MM-DD` (or add that section). It becomes the release notes automatically.
3. Commit and push to `main`.
4. Start the release, either way works:
   - **On GitHub:** *Actions → Release → "Run workflow"* on `main`. The tag `v<versionName>` is created automatically.
   - **Via tag:**
     ```bash
     git tag v1.1.0
     git push origin v1.1.0
     ```
5. After about 4 minutes, the APK and its SHA-256 checksum appear under **Releases**.

## Signing

Android only installs an update if it is signed with the **same key** as the installed version.

| Build | Key |
|---|---|
| Official releases (release workflow in this repository) | private release key from the repository secrets. The workflow **fails** if the secrets are missing, so no release is ever signed with the public key. |
| Local builds on the maintainer's machine | the same private key, read from `~/.signalo/signing.properties` (never committed) |
| Everyone else (forks, CI builds, development) | the public development key `signing/signalo-shared.keystore` (password `android`) |

The development key is public on purpose, like Android's debug key: builds signed with it can't replace the official app.

### Repository secrets

| Secret | Value |
|---|---|
| `SIGNALO_KEYSTORE_BASE64` | the keystore, Base64-encoded (`base64 -w0 signalo-release.jks`) |
| `SIGNALO_KEYSTORE_PASSWORD` | keystore password |
| `SIGNALO_KEY_ALIAS` | `signalo` |
| `SIGNALO_KEY_PASSWORD` | key password |

Keep the `.jks` file and its passwords safe, e.g. in a password manager. **Without them, no further updates of the installed app are possible.**

### Local signing

`~/.signalo/signing.properties`:

```properties
storeFile=signalo-release.jks
storePassword=…
keyAlias=signalo
keyPassword=…
```

`storeFile` is relative to that folder. Alternatively set the environment variables `SIGNALO_KEYSTORE_FILE`, `SIGNALO_KEYSTORE_PASSWORD`, `SIGNALO_KEY_ALIAS` and `SIGNALO_KEY_PASSWORD`, which take precedence.
