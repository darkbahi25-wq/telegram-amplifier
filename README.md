# Telegram Amplifier — floating AMP button + gain/bass/loudness panel for group calls

Ye package aapke GitHub repo ke liye hai. Isko push karte hi GitHub Actions khud:

1. `DrKLO/Telegram` ko clone karta hai (pin kiye hue commit par),
2. Amplifier patch lagata hai,
3. APK build karta hai,
4. APK ko **Artifacts** me daal deta hai.

Aapko kuch install nahi karna, koi Android Studio nahi chahiye.

---

## 1. Kya milta hai (feature)

**Group call screen me ek gol "AMP" button** (neeche-daayein, bottom bar ke thoda upar).

Uspe tap karne se **AMPLIFIER panel** khulta hai:

| Control | Range | Kya karta hai |
|---|---|---|
| **Power** | ON / OFF | Pura processing on/off |
| **Gain** | 0.25x – 4.00x | Aapki awaaz ka master volume (max +12 dB) |
| **Bass** | -12 dB – +18 dB | Awaaz me garaj / depth (low shelf, 200 Hz) |
| **Loudness** | 0 % – 100 % | Compressor + makeup gain — dheemi awaaz bhi constant loud jaati hai |
| **OUTPUT meter** | live | Aapka outgoing level; laal = limiter kaam kar raha hai |
| **RESET** | — | Gain 1.00x, Bass 0 dB, Loudness 0 % |

- Settings **save** rehti hain (call ke baad bhi yaad rehti hain, app restart ke baad bhi).
- Panel band karne ke liye `×` ya bahar tap karein.
- Har setting **soft limiter** se guzarti hai — max par bhi awaaz phatti (clip) nahi hai.

### Andar kaise kaam karta hai (2 line)

Call ka microphone WebRTC ke `WebRtcAudioRecord` se aata hai. Patch usi jagah
`MicAmplifier.process()` call karta hai — **encoding se pehle, native `dataIsRecorded()`
se just pehle**. Matlab jo samples bahar jaate hain, wahi process hote hain. Koi
native / C++ change nahi, koi extra permission nahi, koi recording nahi.

---

## 2. Push kaise karein (3 step)

1. GitHub par naya repo banayein (public ya private, dono chalega).
2. Is zip ko extract karein, **andar ki saari files** repo ke root me daalein
   (`.github` folder bhi — hidden hota hai, use miss na karein). Aisa dikhna chahiye:

   ```
   your-repo/
   ├── .github/workflows/build-apk.yml
   ├── patch/apply_patches.py
   ├── patch/applied-changes.diff   (reference — koi kaam nahi karta, sirf dekhne ke liye)
   ├── overlay/...
   └── README.md
   ```

3. Push karein:

   ```bash
   git init
   git add -A
   git commit -m "Telegram Amplifier"
   git branch -M main
   git remote add origin https://github.com/<aapka-user>/<repo>.git
   git push -u origin main
   ```

Bas. Build khud start ho jaayega.

> Note: `.github/workflows/build-apk.yml` sirf tab chalta hai jab wo **default branch**
> (`main` ya `master`) par push ho. Pehli baar push karte hi run shuru ho jaata hai.

---

## 3. APK kahan milega

1. GitHub repo → **Actions** tab.
2. Left me **"Build Telegram APK (Amplifier)"** → sabse naya run kholеin.
3. Neeche **Artifacts** → **`telegram-amplifier-apk`** download karein (zip).
4. Zip me:
   - `TMessagesProj_App-afat-debug.apk` — yahi install karna hai
   - `*.apk.sha256` — checksum

Phone par install karne ke liye "unknown sources" allow karna padega.

**Package name:** `org.telegram.messenger.beta` — official Telegram ke saath-saath
install ho jaata hai (alag app). Agar aapke phone me official **Telegram Beta**
(`org.telegram.messenger.beta`) pehle se hai to use uninstall karein, warna install fail hoga.

**Time:** pehla build ~45–75 min (native C++ compile hota hai), uske baad Gradle cache
ki wajah se ~25–40 min.

**Free minutes:** private repo par GitHub ka 2000 min/month quota hai — har build
~1 ghanta leta hai, to ~30 build/month. Public repo par quota nahi.

---

## 4. Settings jo badal sakte hain

Workflow file ke top par (ya Actions → Run workflow me):

| Setting | Default | Matlab |
|---|---|---|
| `upstream_sha` | `4a0740dc…` (v13.4.6, 8 Dec 2026) | Telegram ka wo commit jispar patch tested hai |
| `abis` | `arm64-v8a` | Kaunse CPU ke liye build ho. Sirf arm64 = ~4x fast build, ~99% phones |

**Sabhi phones ke liye (slow):** Actions → Run workflow → `abis` = `arm64-v8a,armeabi-v7a`
(ya `arm64-v8a,armeabi-v7a,x86,x86_64` universal ke liye — build ~3–4 ghante).

**Naya Telegram version:** `upstream_sha` ko naye commit se badal dein. Patch anchor-based
hai; agar upstream ne wahi lines badli hain to build **saaf error** dega ("anchor not found
in <file>") — chupchaap galat APK nahi banega. Us case me `patch/apply_patches.py` ke us
file ke anchor ko naye code se match kar dein.

---

## 5. Patch kya-kya chhedta hai (total ~20 lines)

| File | Change |
|---|---|
| `TMessagesProj_Modules/webrtc/.../WebRtcAudioRecord.java` | 9 lines: recording loop me samples process karke hi engine ko do |
| `TMessagesProj/.../ui/GroupCallActivity.java` | 2 lines: group call screen me floating button lagao |
| `TMessagesProj/.../voip/CallAudioDevice.java` | 4 lines: Amplifier ON ho to Java audio module force karo (isi ka audio Java se guzarta hai) |
| `TMessagesProj_App/build.gradle` | 2x2 lines: ABIs `-PAMP_ABIS` se aayein (fast build) |

Nayi files:

| File | Kya hai |
|---|---|
| `org/webrtc/audio/MicAmplifier.java` | DSP: gain, bass shelf, compressor, soft limiter (pure Java, ~200 lines) |
| `org/telegram/ui/Components/AmplifierOverlay.java` | Floating button + panel UI, settings save/load |

Sab kuch `patch/apply_patches.py` lagata hai, aur **dobara chalane par safe** hai
(already patched ho to skip).

---

## 6. Honest limitations

- **Panel sirf group call screen me hai** (jaisa aapne chaha). Lekin Power ON hone par
  processing **har call ke mic** par lagti hai, kyunki hook audio-device level par hai.
  1:1 call me control karne ka button nahi hai.
- Telegram ki taraf se WebRTC ka apna AGC/noise-suppression bhi chalta hai. Wo boost ko
  thoda "normalise" kar sakta hai — isliye Loudness + Gain dono use karna best result deta hai.
- Boost ke baad hardware echo-cancellation thoda kam effective ho sakta hai (speaker par
  echo zyada aa sakta hai). Headphones par sabse saaf chalega.
- Ye unofficial build hai — Telegram se affiliated nahi. Naam/logo official Telegram ke
  use na karein, aur APK ko public distribute karne se pehle apna `api_id` lein
  (README of upstream: "Creating your Telegram Application").
- Debug build hai (repo ka dummy keystore). Roz-marra install ke liye theek hai; Play Store
  par publish karne layak nahi. Release signing chahiye to bataayein — workflow me add kar denge.

---

## 7. Agar build fail ho

| Error | Fix |
|---|---|
| `anchor not found in <file>` | Upstream code badal gaya. `upstream_sha` pin karein (default) ya anchor update karein. |
| `SDK location not found` | Workflow ka "Install Android SDK packages" step dekhein — `ANDROID_HOME` set hona chahiye. |
| `Could not resolve ...` | Network hiccup — Actions me **Re-run failed jobs**. |
| Build 6 ghante par cancel | `abis` sirf `arm64-v8a` rakhein. |
| APK install nahi ho raha | Purana `org.telegram.messenger.beta` uninstall karein. |

Logs me `[apply_patches] OK — Amplifier is in place.` dikhna chahiye — iska matlab patch
sahi laga.
