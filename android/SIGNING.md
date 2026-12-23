# Signing and releasing PetCheck (Google Play)

Two keys are involved, and only one of them is ours to keep:

| Key | Who holds it | What it does | If lost |
|---|---|---|---|
| **App signing key** | Google (Play App Signing) | Signs the app that phones install | Nothing to do: Google keeps it |
| **Upload key** (`petcheck-upload.jks`) | Us | Proves an upload to the Play Console came from us | Ask Google to reset it (below); takes a few days |

## Where the upload key lives

- **Working copy:** `~/.config/petcheck/petcheck-upload.jks` and `~/.config/petcheck/signing.properties`
  (the password), both mode 600, outside this repo. `app/build.gradle.kts` reads them; when they are
  missing, release builds are simply unsigned.
- **Password backup:** Bitwarden secure note "PetCheck upload key (Google Play)".
- **Key file backup:** the RECOVERY USB stick, folder `petcheck-backup/` (key + a README with the
  restore steps; the password is deliberately not on the stick).
- **Fingerprint** (to check any copy is the right key):
  `SHA-256 AE:B8:30:53:78:CB:89:01:E4:C8:42:F8:84:4B:D5:CD:DF:DA:E6:D8:E6:F4:0A:FA:5C:D9:0B:8B:74:DD:68:D3`
  Check with `keytool -list -keystore ~/.config/petcheck/petcheck-upload.jks`.

Never put the key or password in git, cloud drives, email, or on `/mnt/ssd` (NTFS: file
permissions are ignored there).

## Restore on a new machine

```bash
mkdir -p ~/.config/petcheck && chmod 700 ~/.config/petcheck
cp /media/$USER/RECOVERY/petcheck-backup/petcheck-upload.jks ~/.config/petcheck/
chmod 600 ~/.config/petcheck/petcheck-upload.jks
printf 'PETCHECK_UPLOAD_STORE=%s\nPETCHECK_UPLOAD_PASSWORD=%s\n' \
  ~/.config/petcheck/petcheck-upload.jks '<password from Bitwarden>' > ~/.config/petcheck/signing.properties
chmod 600 ~/.config/petcheck/signing.properties
```

The USB is FAT32 and isn't mounted automatically: `udisksctl mount -b /dev/sdX1` (find it with
`lsblk -f`, label RECOVERY), and `udisksctl unmount -b /dev/sdX1 && udisksctl power-off -b /dev/sdX`
before unplugging.

## Release a new version

1. Bump `versionCode` (must go up by at least 1 every upload) and `versionName` in
   `app/build.gradle.kts`.
2. Build and check:
   ```bash
   export JAVA_HOME=/mnt/ssd/android/jdk ANDROID_HOME=/mnt/ssd/android/sdk GRADLE_USER_HOME=/mnt/ssd/android/gradle-home
   ./gradlew testDebugUnitTest lintRelease bundleRelease
   $JAVA_HOME/bin/jarsigner -verify app/build/outputs/bundle/release/app-release.aab   # "jar verified."
   ```
3. Play Console › PetCheck › Test and release › pick the track (internal / closed / production) ›
   Create new release › upload `app/build/outputs/bundle/release/app-release.aab` › release notes ›
   review › roll out.

## Lost or leaked upload key

Play Console › PetCheck › Test and release › App integrity › App signing › **Request upload key
reset**. Generate a new key first (`keytool -genkeypair -keystore new.jks -storetype PKCS12 -alias
upload -keyalg RSA -keysize 4096 -validity 10000`), export its certificate
(`keytool -export -rfc -keystore new.jks -alias upload -file upload_certificate.pem`) and upload the
`.pem` with the request. Then update `~/.config/petcheck` and both backups.

## Testing on a phone without Play

Sideloaded builds are signed with a different key than Play's, so **uninstall the sideloaded copy
before installing from a Play testing link** (and the other way round).

```bash
# Wireless debugging: phone › Developer options › Wireless debugging › Pair with code
adb mdns services                          # shows the pairing and connect ports
adb pair <ip>:<pairing-port> <code> && adb connect <ip>:<connect-port>
java -jar bundletool-all.jar build-apks --bundle app/build/outputs/bundle/release/app-release.aab \
  --output /tmp/petcheck.apks --connected-device && \
java -jar bundletool-all.jar install-apks --apks /tmp/petcheck.apks
```
