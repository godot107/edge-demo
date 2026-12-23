# PetCheck: Google Play Console answers (copy and paste)

App id `com.williemaize.petcheck` · developer WillieMaize (personal account) · version 1.0 (code 1)
Upload: `android/app/build/outputs/bundle/release/app-release.aab` (`./gradlew bundleRelease`)

## Store listing

**App name** (30 max): `PetCheck: Cat or Dog?`

**Short description** (80 max):
`Point your camera at a pet. AI on your phone says cat or dog. Offline, private.`

**Full description:**

```
Is it a cat or a dog? Point your camera at a pet, or pick a photo, and PetCheck answers in a fraction of a second.

The answer comes from a small AI image model that runs entirely on your phone. There is no server: the app has no internet permission, so your camera and photos never leave the device.

WHAT IT DOES
• Camera: live answers while you point the phone at a cat or a dog
• Photo: pick one picture with Android's photo picker; the app sees only the photo you choose
• Self-check: runs six built-in test photos and shows how closely your phone matches the scores the model gave on a computer

HOW GOOD IT IS
On 3,669 test photos it had never seen, the model was right 96.5% of the time. It only knows two answers, so a photo of a rabbit or a toaster still gets "cat" or "dog": read the percentage, and treat a low score as "not sure". Clear photos of a single pet work best.

PRIVACY
No account, no ads, no analytics, no data collected. Privacy policy: https://williemaize.com/petcheck/privacy/

CREDITS
Model trained on the Oxford-IIIT Pet Dataset (Parkhi, Vedaldi, Zisserman and Jawahar, 2012), licensed CC BY-SA 4.0; the test photos and the photos in the screenshots come from it. On-device inference by ONNX Runtime (MIT License).
```

**Graphics** (this folder):
- App icon 512×512: `icon-512.png`
- Feature graphic 1024×500: `feature-1024x500.png`
- Phone screenshots (1080×2400, API 36 emulator, demo-mode status bar): `1_dog.png`, `2_cat.png`, `3_kitten.png`, `4_selfcheck.png`

**Category:** Apps › Tools · **Tags:** none needed
**Contact email:** business@williemaize.com · **Website:** https://williemaize.com/petcheck/
**Privacy policy URL:** https://williemaize.com/petcheck/privacy/

## App content (Policy and programs › App content)

| Form | Answer |
|---|---|
| Privacy policy | https://williemaize.com/petcheck/privacy/ |
| App access | All functionality available without special access (no login) |
| Ads | No, the app does not contain ads |
| Content rating | Category "Utility, Productivity, Communication, or Other"; answer No to every content question (no violence, sexual content, profanity, drugs, gambling, user interaction, sharing of location or personal info, purchases) |
| Target audience | 13 and over (not designed for children, so the Families policy doesn't apply) |
| Data safety | Does the app collect or share user data? **No**. (Camera frames and the picked photo are processed only on device, never sent; the app has no INTERNET permission) |
| Government app | No |
| Financial features | None |
| Health | None |
| News app | No |
| Trader status (account) | Non-trader (free, no ads, no purchases) |

## Closed test (required for new personal accounts)

- Track: Testing › Closed testing › create track "testers"; testers = a Google Group (people join themselves; no emails collected by Willie)
- Need **12+ testers opted in for 14 days in a row** before applying for production
- Release notes: `First test build: cat-or-dog from the camera or a photo, fully on device.`
- What to ask testers: install from the opt-in link, try the camera and 3+ photos of real pets, open it on a few different days, report anything odd to business@williemaize.com
