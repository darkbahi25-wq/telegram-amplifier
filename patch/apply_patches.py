#!/usr/bin/env python3
"""
Telegram Amplifier — applies the patch to a clean DrKLO/Telegram checkout.

Usage:  python3 patch/apply_patches.py <path-to-telegram-checkout>

It does two things:
  1. copies the new files (MicAmplifier.java, AmplifierOverlay.java) into the tree;
  2. makes a handful of small, anchored edits in existing files.

Every edit is anchored on exact text from the upstream commit this package was
built against (see UPSTREAM_SHA in .github/workflows/build-apk.yml). If an
anchor is not found the script stops with a non-zero exit code and tells you
which file changed upstream — it never leaves a half-patched tree silently.
Running it twice is safe.
"""

import os
import shutil
import sys

OVERLAY_FILES = [
    "TMessagesProj_Modules/webrtc/src/main/java/org/webrtc/audio/MicAmplifier.java",
    "TMessagesProj/src/main/java/org/telegram/ui/Components/AmplifierOverlay.java",
]

RECORD = "TMessagesProj_Modules/webrtc/src/main/java/org/webrtc/audio/WebRtcAudioRecord.java"

EDITS = [
    # --- 1. WebRtcAudioRecord: run every recorded chunk through the amplifier ---
    {
        "file": RECORD,
        "marker": "// >>> Telegram Amplifier: format",
        "old": "  private long nativeAudioRecord;",
        "new": "  private long nativeAudioRecord;\n"
               "\n"
               "  // >>> Telegram Amplifier: format of the current recording, for MicAmplifier\n"
               "  private int amplifierChannels = 1;\n"
               "  private int amplifierSampleRate = 48000;",
    },
    {
        "file": RECORD,
        "marker": "// >>> Telegram Amplifier: capture format",
        "old": "    final int bytesPerFrame = channels * getBytesPerSample(audioFormat);\n"
               "    final int framesPerBuffer = sampleRate / BUFFERS_PER_SECOND;",
        "new": "    final int bytesPerFrame = channels * getBytesPerSample(audioFormat);\n"
               "    final int framesPerBuffer = sampleRate / BUFFERS_PER_SECOND;\n"
               "    // >>> Telegram Amplifier: capture format\n"
               "    amplifierChannels = channels;\n"
               "    amplifierSampleRate = sampleRate;",
    },
    {
        "file": RECORD,
        "marker": "// >>> Telegram Amplifier: process",
        "old": "            WebRtcAudioRecordJni.get()\n"
               "                .dataIsRecorded(\n"
               "                    nativeAudioRecord, WebRtcAudioRecord.this, bytesRead, captureTimeNs);",
        "new": "            // >>> Telegram Amplifier: process — gain / bass / loudness, on the samples that go out\n"
               "            MicAmplifier.process(byteBuffer, bytesRead, amplifierChannels, amplifierSampleRate);\n"
               "            WebRtcAudioRecordJni.get()\n"
               "                .dataIsRecorded(\n"
               "                    nativeAudioRecord, WebRtcAudioRecord.this, bytesRead, captureTimeNs);",
    },
    # --- 2. Group call screen: floating AMP button ---
    {
        "file": "TMessagesProj/src/main/java/org/telegram/ui/GroupCallActivity.java",
        "marker": "// >>> Telegram Amplifier: button",
        "old": "        ViewCompat.setOnApplyWindowInsetsListener(containerView, this::onApplyWindowInsets);\n"
               "    }",
        "new": "        ViewCompat.setOnApplyWindowInsetsListener(containerView, this::onApplyWindowInsets);\n"
               "        // >>> Telegram Amplifier: button\n"
               "        org.telegram.ui.Components.AmplifierOverlay.attach(containerView);\n"
               "    }",
    },
    # --- 3. Force the Java audio device module: the only one whose samples pass through Java ---
    {
        "file": "TMessagesProj/src/main/java/org/telegram/messenger/voip/CallAudioDevice.java",
        "marker": "// >>> Telegram Amplifier: adm",
        "old": "    public static int getMode(int account) {\n"
               "        final String name = getModeName(account);",
        "new": "    public static int getMode(int account) {\n"
               "        // >>> Telegram Amplifier: adm — the Java module is the one we can process\n"
               "        if (org.webrtc.audio.MicAmplifier.isEnabled()) {\n"
               "            return prepare(MODE_JAVA);\n"
               "        }\n"
               "        final String name = getModeName(account);",
    },
    # --- 4. Which ABIs to build. arm64-v8a only = ~4x faster native build ---
    {
        "file": "TMessagesProj_App/build.gradle",
        "marker": "// >>> Telegram Amplifier: abis",
        "all": True,
        "old": '                abiFilters "armeabi-v7a", "arm64-v8a", "x86", "x86_64"',
        "new": "                // >>> Telegram Amplifier: abis — ABIs come from -PAMP_ABIS\n"
               '                abiFilters(*(project.findProperty("AMP_ABIS") ?: "arm64-v8a").toString().replace(" ", "").split(","))',
    },
]


def fail(message):
    sys.stderr.write("\n[apply_patches] FAILED: " + message + "\n")
    sys.exit(1)


def main():
    root = os.path.abspath(sys.argv[1] if len(sys.argv) > 1 else ".")
    here = os.path.dirname(os.path.abspath(__file__))
    overlay = os.path.join(os.path.dirname(here), "overlay")

    if not os.path.isdir(os.path.join(root, "TMessagesProj")):
        fail(root + " does not look like a Telegram checkout (no TMessagesProj folder)")

    # --- 1. new files
    for relative in OVERLAY_FILES:
        source = os.path.join(overlay, relative)
        target = os.path.join(root, relative)
        if not os.path.isfile(source):
            fail("missing overlay file in the package: " + source)
        os.makedirs(os.path.dirname(target), exist_ok=True)
        shutil.copyfile(source, target)
        print("[apply_patches] copied  " + relative)

    # --- 2. anchored edits
    for edit in EDITS:
        relative = edit["file"]
        marker = edit["marker"]
        old = edit["old"]
        new = edit["new"]
        path = os.path.join(root, relative)
        if not os.path.isfile(path):
            fail("file not found: " + relative)

        with open(path, "r", encoding="utf-8") as handle:
            text = handle.read()

        if marker in text:
            print("[apply_patches] already patched  " + relative + "  (" + marker + ")")
            continue

        count = text.count(old)
        if count == 0:
            fail("anchor not found in " + relative + "\n"
                 "  Upstream changed this file. Build the pinned commit (see README) or update the anchor.")
        if count > 1 and not edit.get("all"):
            fail("anchor is ambiguous in " + relative + " (" + str(count) + " matches)")

        text = text.replace(old, new)
        with open(path, "w", encoding="utf-8") as handle:
            handle.write(text)
        print("[apply_patches] patched  " + relative + "  (" + str(count) + "x)")

    # --- 3. verification
    problems = []
    for relative in OVERLAY_FILES:
        if not os.path.isfile(os.path.join(root, relative)):
            problems.append("missing " + relative)
    for edit in EDITS:
        with open(os.path.join(root, edit["file"]), "r", encoding="utf-8") as handle:
            if edit["marker"] not in handle.read():
                problems.append("marker missing in " + edit["file"])
    if problems:
        fail("verification failed: " + "; ".join(problems))

    print("[apply_patches] OK — Amplifier is in place.")


if __name__ == "__main__":
    main()
