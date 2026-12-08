# WP3.4: create the release signing key (operator)

**Why it matters:** every future build of the product is signed with this key. Android refuses an update signed with a different key, and the uninstall that follows wipes the stored Mac password and the Bluetooth pairing. **Never lose or rotate it.** The agent never sees the password: you type it into prompts that don't echo.

**What you get:**
- the keystore at `~/Keys/claudesk-companion-release.p12`: outside every repo, not in an iCloud-synced folder, readable only by you;
- four lines in `~/.gradle/gradle.properties` (also yours only) that the build reads.

**Format:** PKCS12 (the JDK default). In a PKCS12 keystore the key password is the store password, so you choose **one** password.

## Steps (paste into your own Terminal, not into Claude)

Open Terminal.app and paste this whole block. `keytool` asks for the new password twice, then the next prompt asks for it once more so it can be written to `gradle.properties`. None of the three prompts echoes.

```zsh
mkdir -p ~/Keys && chmod 700 ~/Keys
keytool -genkeypair -v \
  -keystore ~/Keys/claudesk-companion-release.p12 -storetype PKCS12 \
  -alias claudesk-companion -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Claudesk Companion"
chmod 600 ~/Keys/claudesk-companion-release.p12
read -rs "PW?Same keystore password again (for gradle.properties): "; echo
mkdir -p ~/.gradle && touch ~/.gradle/gradle.properties && chmod 600 ~/.gradle/gradle.properties
printf '%s\n' \
  "CLAUDESK_RELEASE_STORE_FILE=$HOME/Keys/claudesk-companion-release.p12" \
  "CLAUDESK_RELEASE_STORE_PASSWORD=$PW" \
  "CLAUDESK_RELEASE_KEY_ALIAS=claudesk-companion" \
  "CLAUDESK_RELEASE_KEY_PASSWORD=$PW" >> ~/.gradle/gradle.properties
unset PW; echo "done"
```

## Back it up (before you forget)

In your password manager, make **one entry** holding:
- the password;
- the file `~/Keys/claudesk-companion-release.p12`, as an attachment;
- the alias `claudesk-companion`.

## Then tell the agent "key done"

The agent then checks the following, never printing the password:
- the keystore exists outside the repo and holds one private key;
- the four property names are set;
- a release-signed harness build carries that key's fingerprint and installs on the `<oneplus>` next to the debug build.

The certificate's SHA-256 fingerprint is public and is recorded in `probes.md`. Nothing secret is.

**Identity choices** (from the plan; tell the agent if you want them changed *before* running the block):
- **Validity:** 10 000 days (about 27 years).
- **Key:** RSA 4096.
- **Name (DN):** just `CN=Claudesk Companion`, with no personal or organisation names.
