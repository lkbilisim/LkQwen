name: LK Qwen Android APK
on:
  workflow_dispatch:
    inputs:
      rebuild_native:
        description: 'Rebuild llama.cpp ARM64 from source rather than reuse the verified previous engine'
        type: boolean
        default: false
  push:
    branches: [main, ultron-android-integration]
    paths:
      - 'app/**'
      - 'tests/**'
      - 'scripts/**'
      - 'vendor/**'
      - '.gitmodules'
      - '*.gradle'
      - '.github/workflows/android.yml'
      - '.github/workflows/wake-evaluation.yml'
      - 'validation/**'
permissions:
  contents: write
concurrency:
  group: lkqwen-android-${{ github.ref }}
  cancel-in-progress: true
jobs:
  live-model:
    uses: ./.github/workflows/ultron-live-model.yml
  wake-voice:
    uses: ./.github/workflows/wake-evaluation.yml
  build:
    needs: [live-model, wake-voice]
    # Always compile and lint for diagnostics; publishing remains strictly gated.
    if: ${{ !cancelled() }}
    runs-on: ubuntu-24.04
    timeout-minutes: 45
    steps:
      - uses: actions/checkout@v4
        with:
          submodules: recursive
          fetch-depth: 0
      - uses: actions/setup-python@v5
        with:
          python-version: "3.11"
      - name: Prepare complete pinned upstream Python package and test bridge
        run: |
          test "$(git -C vendor/OpenUltron rev-parse HEAD)" = c80aa57818102074798c1379539412c5e11f9794
          python3 scripts/prepare_ultron.py vendor/OpenUltron app/build/generated/ultron-python --assets app/src/main/assets/upstream
          PYTHONPATH=app/build/generated/ultron-python:app/src/main/python python3 tests/test_ultron_android.py
      - uses: actions/setup-java@v4
        with:
          distribution: temurin
          java-version: '17'
      - uses: gradle/actions/setup-gradle@v4
        with:
          gradle-version: '8.13'
      - uses: android-actions/setup-android@v3
        with:
          packages: 'platform-tools'
      - name: Reuse verified native ARM64 engine (b12249 unchanged)
        id: reuse
        if: ${{ github.event_name != 'workflow_dispatch' || !inputs.rebuild_native }}
        env:
          GH_TOKEN: ${{ github.token }}
          GH_REPO: ${{ github.repository }}
        run: |
          DIR="$RUNNER_TEMP/lkqwen-native-cache"
          mkdir -p "$DIR" app/src/main/jniLibs/arm64-v8a app/src/main/assets
          if gh release download v0.2.1-q6 --pattern LKQwen-0.2.1-q6.apk --dir "$DIR" && \
             (cd "$DIR" && printf '%s  %s\n' '752246d729b90a0b3e735e587ffcc5b454a1a9ed0e4d22a0a8546de3291f4fa4' LKQwen-0.2.1-q6.apk | sha256sum -c -) && \
             unzip -p "$DIR/LKQwen-0.2.1-q6.apk" lib/arm64-v8a/liblkqwen.so > app/src/main/jniLibs/arm64-v8a/liblkqwen.so && \
             unzip -p "$DIR/LKQwen-0.2.1-q6.apk" assets/llama-cpp-LICENSE.txt > app/src/main/assets/llama-cpp-LICENSE.txt && \
             test -s app/src/main/assets/llama-cpp-LICENSE.txt && \
             readelf -h app/src/main/jniLibs/arm64-v8a/liblkqwen.so | grep -q 'AArch64'; then
            echo 'ok=true' >> "$GITHUB_OUTPUT"
            echo 'Verified unchanged ARM64 native binary reused.'
          else
            rm -f app/src/main/jniLibs/arm64-v8a/liblkqwen.so app/src/main/assets/llama-cpp-LICENSE.txt
            echo 'ok=false' >> "$GITHUB_OUTPUT"
            echo 'Native reuse unavailable; rebuild from the original source tag.'
          fi
      - name: Android SDK
        run: |
          command -v sdkmanager
          sdkmanager "platforms;android-36" "build-tools;35.0.0"
      - name: Install NDK for ARM64 voice engine
        if: steps.reuse.outputs.ok != 'true'
        run: sdkmanager "ndk;27.2.12479018"
      - name: Build native ARM64 inference engine
        if: steps.reuse.outputs.ok != 'true'
        run: |
          git clone --depth 1 --branch b12249 https://github.com/ggml-org/llama.cpp.git "$RUNNER_TEMP/llama"
          NDK="$ANDROID_HOME/ndk/27.2.12479018"
          cmake -S "$RUNNER_TEMP/llama" -B "$RUNNER_TEMP/native" -G Ninja \
            -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" \
            -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-26 -DANDROID_STL=c++_static \
            -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF \
            -DGGML_NATIVE=OFF -DGGML_CPU_ARM_ARCH=armv8-a -DGGML_CPU_ALL_VARIANTS=OFF \
            -DGGML_BACKEND_DL=OFF -DGGML_OPENMP=OFF -DGGML_LLAMAFILE=OFF \
            -DLLAMA_OPENSSL=OFF -DLLAMA_CURL=OFF -DLLAMA_BUILD_TESTS=OFF \
            -DLLAMA_BUILD_EXAMPLES=OFF -DLLAMA_BUILD_TOOLS=ON -DLLAMA_BUILD_SERVER=ON \
            -DLLAMA_BUILD_UI=OFF -DLLAMA_USE_PREBUILT_UI=OFF -DLLAMA_BUILD_NUMBER=12249
          cmake --build "$RUNNER_TEMP/native" --target llama-server -j 4
          mkdir -p app/src/main/jniLibs/arm64-v8a app/src/main/assets
          cp "$RUNNER_TEMP/native/bin/llama-server" app/src/main/jniLibs/arm64-v8a/liblkqwen.so
          cp "$RUNNER_TEMP/llama/LICENSE" app/src/main/assets/llama-cpp-LICENSE.txt
          file app/src/main/jniLibs/arm64-v8a/liblkqwen.so
          "$NDK/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-readelf" -d app/src/main/jniLibs/arm64-v8a/liblkqwen.so
      - name: Bundle pinned Turkish speech recognition and keyword model
        run: |
          DIR=app/src/main/assets/seda
          mkdir -p "$DIR"
          BASE=https://huggingface.co/atasoglu/seda-v0.2/resolve/032365c4fbe10411e3ae367b5f2e8eabb0711a82
          for F in encoder.int8.onnx decoder.onnx joiner.int8.onnx; do
            curl -fL --retry 3 --connect-timeout 30 --max-time 300 "$BASE/c8/$F" -o "$DIR/$F"
            test -s "$DIR/$F"
            curl -fL --retry 3 --connect-timeout 30 --max-time 300 "$BASE/c32/$F" -o "$DIR/command-$F"
            test -s "$DIR/command-$F"
          done
          curl -fL --retry 3 "$BASE/lm/rnnlm.int8.onnx" -o "$DIR/rnnlm.int8.onnx"
          curl -fL --retry 3 "$BASE/tokens.txt" -o "$DIR/tokens.txt"
          python3 validation/voice_hotwords.py "$DIR/tokens.txt" "$DIR/assistant-hotwords.txt"
          curl -fL --retry 3 "$BASE/README.md" -o "$DIR/MODEL-CARD.md"
          curl -fL --retry 3 'https://creativecommons.org/licenses/by-sa/4.0/legalcode.txt' -o "$DIR/MODEL-LICENSE.txt"
          printf '%s\n' 'Seda v0.2 by atasoglu — CC BY-SA 4.0' 'https://huggingface.co/atasoglu/seda-v0.2' 'Pinned upstream revision: 032365c4fbe10411e3ae367b5f2e8eabb0711a82; c8 and c32 ONNX exports of the same transducer, upstream RNN LM and tokens reused unchanged.' > "$DIR/MODEL-NOTICE.txt"
          (cd "$DIR" && sha256sum encoder.int8.onnx decoder.onnx joiner.int8.onnx command-encoder.int8.onnx command-decoder.onnx command-joiner.int8.onnx rnnlm.int8.onnx tokens.txt assistant-hotwords.txt > SHA256SUMS.txt)
          cat "$DIR/SHA256SUMS.txt"
      - name: Bundle verified local neural Turkish voice
        run: |
          mkdir -p app/libs app/src/main/assets/neural "$RUNNER_TEMP/neural-model"
          curl -fL --retry 3 --connect-timeout 30 --max-time 300 \
            'https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-2.0.4.aar' \
            -o app/libs/sherpa-onnx-2.0.4.aar
          echo '1a0408dd0b315e20c2f7a340476c56e5581e923f44e0dc38e9f7750640905efc  app/libs/sherpa-onnx-2.0.4.aar' | sha256sum -c -
          unzip -tq app/libs/sherpa-onnx-2.0.4.aar
          curl -fL --retry 3 --connect-timeout 30 --max-time 300 \
            'https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2' \
            -o "$RUNNER_TEMP/neural-model/model.tar.bz2"
          (cd "$RUNNER_TEMP/neural-model" && echo '82fa96f91c4ef8abaae3a14a3f4153facf88bed821d1f7331cec2700f432c427  model.tar.bz2' | sha256sum -c -)
          tar -xjf "$RUNNER_TEMP/neural-model/model.tar.bz2" -C "$RUNNER_TEMP/neural-model"
          DIR="$RUNNER_TEMP/neural-model/sherpa-onnx-supertonic-3-tts-int8-2026-05-11"
          for F in duration_predictor.int8.onnx text_encoder.int8.onnx vector_estimator.int8.onnx vocoder.int8.onnx tts.json unicode_indexer.bin voice.bin; do
            test -s "$DIR/$F"
            cp "$DIR/$F" app/src/main/assets/neural/
          done
          curl -fL --retry 3 --connect-timeout 30 'https://huggingface.co/Supertone/supertonic-3/resolve/main/LICENSE' -o app/src/main/assets/neural/MODEL-LICENSE.txt
          curl -fL --retry 3 --connect-timeout 30 'https://raw.githubusercontent.com/k2-fsa/sherpa-onnx/v2.0.4/LICENSE' -o app/src/main/assets/neural/ENGINE-LICENSE.txt
          test -s app/src/main/assets/neural/MODEL-LICENSE.txt
          test -s app/src/main/assets/neural/ENGINE-LICENSE.txt
          printf '%s\n' 'Supertonic 3, Copyright (c) 2026 Supertone Inc.' 'INT8 converted/packaged by sherpa-onnx upstream; unchanged files reused in this application.' 'The model is governed by MODEL-LICENSE.txt, especially paragraph 5 and Attachment A. Use and redistribution are subject to those restrictions.' > app/src/main/assets/neural/MODEL-NOTICE.txt
          (cd app/src/main/assets/neural && sha256sum *.onnx *.bin tts.json > SHA256SUMS.txt)
      - name: Smoke test local Turkish speech on Linux CPU
        run: |
          mkdir -p "$RUNNER_TEMP/tts-test"
          curl -fL --retry 3 --connect-timeout 30 --max-time 300 \
            'https://github.com/k2-fsa/sherpa-onnx/releases/download/v2.0.4/sherpa-onnx-v2.0.4-linux-x64-shared.tar.bz2' \
            -o "$RUNNER_TEMP/tts-test/engine.tar.bz2"
          (cd "$RUNNER_TEMP/tts-test" && echo '941e4d2617bd6cc7a57c0b5db13d1066cecaf1972c500e885bbfd754d441f4d0  engine.tar.bz2' | sha256sum -c -)
          tar -xjf "$RUNNER_TEMP/tts-test/engine.tar.bz2" -C "$RUNNER_TEMP/tts-test"
          EXE=$(find "$RUNNER_TEMP/tts-test" -type f -name sherpa-onnx-offline-tts -print -quit)
          test -x "$EXE"
          LIB=$(find "$RUNNER_TEMP/tts-test" -type f -name 'libonnxruntime.so*' -printf '%h\n' | head -n1)
          DIR="$PWD/app/src/main/assets/neural"
          LD_LIBRARY_PATH="$LIB:$LD_LIBRARY_PATH" "$EXE" \
            --supertonic-duration-predictor="$DIR/duration_predictor.int8.onnx" \
            --supertonic-text-encoder="$DIR/text_encoder.int8.onnx" \
            --supertonic-vector-estimator="$DIR/vector_estimator.int8.onnx" \
            --supertonic-vocoder="$DIR/vocoder.int8.onnx" \
            --supertonic-tts-json="$DIR/tts.json" \
            --supertonic-unicode-indexer="$DIR/unicode_indexer.bin" \
            --supertonic-voice-style="$DIR/voice.bin" --sid=0 --lang=tr \
            --output-filename="$RUNNER_TEMP/tts-test/mehir-test.wav" "Efendim, seni dinliyorum."
          python3 -c 'import sys,wave; w=wave.open(sys.argv[1]); assert w.getnframes()>w.getframerate()//2; assert any(w.readframes(w.getnframes())); print(w.getframerate(),w.getnframes())' "$RUNNER_TEMP/tts-test/mehir-test.wav"
      - name: Test local command routing
        run: |
          mkdir -p "$RUNNER_TEMP/lkqwen-tests"
          javac -encoding UTF-8 -d "$RUNNER_TEMP/lkqwen-tests" app/src/main/java/com/lodoskent/lkqwen/ActionRouter.java app/src/main/java/com/lodoskent/lkqwen/VoiceText.java app/src/main/java/com/lodoskent/lkqwen/AlarmTime.java app/src/main/java/com/lodoskent/lkqwen/SpeechText.java tests/SpeechTextSelfTest.java tests/ActionRouterSelfTest.java tests/VoiceTextSelfTest.java tests/AlarmTimeSelfTest.java app/src/main/java/com/lodoskent/lkqwen/WakeTokens.java app/src/main/java/com/lodoskent/lkqwen/TaskIntent.java app/src/main/java/com/lodoskent/lkqwen/ReportPriority.java tests/WakeTokensSelfTest.java tests/TaskIntentSelfTest.java app/src/main/java/com/lodoskent/lkqwen/ReminderTime.java app/src/main/java/com/lodoskent/lkqwen/InboxSources.java app/src/main/java/com/lodoskent/lkqwen/InboxEvidence.java tests/ReminderInboxSelfTest.java app/src/main/java/com/lodoskent/lkqwen/AlarmCommand.java app/src/main/java/com/lodoskent/lkqwen/ReminderCommand.java app/src/main/java/com/lodoskent/lkqwen/MessageCommand.java tests/PhoneOperationsSelfTest.java app/src/main/java/com/lodoskent/lkqwen/VoiceLifecyclePolicy.java app/src/main/java/com/lodoskent/lkqwen/MailAccessPolicy.java app/src/main/java/com/lodoskent/lkqwen/VoiceCapturePolicy.java app/src/main/java/com/lodoskent/lkqwen/WakeAudioBuffer.java app/src/main/java/com/lodoskent/lkqwen/PlaybackGuard.java tests/AccessVoiceSelfTest.java
          java -cp "$RUNNER_TEMP/lkqwen-tests" com.lodoskent.lkqwen.WakeTokensSelfTest app/src/main/assets/seda/tokens.txt
          java -cp "$RUNNER_TEMP/lkqwen-tests" com.lodoskent.lkqwen.TaskIntentSelfTest
          java -cp "$RUNNER_TEMP/lkqwen-tests" com.lodoskent.lkqwen.PhoneOperationsSelfTest
          java -cp "$RUNNER_TEMP/lkqwen-tests" com.lodoskent.lkqwen.ReminderInboxSelfTest
          java -cp "$RUNNER_TEMP/lkqwen-tests" com.lodoskent.lkqwen.AccessVoiceSelfTest
          python3 tests/check_voice_architecture.py
          java -cp "$RUNNER_TEMP/lkqwen-tests" com.lodoskent.lkqwen.ActionRouterSelfTest
          java -cp "$RUNNER_TEMP/lkqwen-tests" com.lodoskent.lkqwen.VoiceTextSelfTest
          java -cp "$RUNNER_TEMP/lkqwen-tests" com.lodoskent.lkqwen.AlarmTimeSelfTest
          java -cp "$RUNNER_TEMP/lkqwen-tests" com.lodoskent.lkqwen.SpeechTextSelfTest
      - name: Build APK
        run: gradle --no-daemon :app:assembleDebug
      - name: Android static lint audit
        id: lint
        run: gradle --no-daemon :app:lintDebug
      - name: Reject unexpected Android lint warnings
        run: python3 tests/check_lint.py app/build/reports/lint-results-debug.xml
      - name: Verify APK
        run: |
          APK=app/build/outputs/apk/debug/app-debug.apk
          unzip -tq "$APK"
          unzip -l "$APK" | grep "lib/arm64-v8a/libpython3.11.so"
          unzip -l "$APK" | grep "assets/upstream/LICENSE.txt"
          unzip -l "$APK" | grep "assets/upstream/NOTICE.txt"
          python3 - "$APK" <<'PY'
          import io, sys, zipfile
          with zipfile.ZipFile(sys.argv[1]) as apk:
              entries = []
              for name in apk.namelist():
                  if name.startswith("assets/chaquopy/") and (name.endswith(".imy") or name.endswith(".zip")):
                      try:
                          with zipfile.ZipFile(io.BytesIO(apk.read(name))) as content:
                              entries.extend(content.namelist())
                      except zipfile.BadZipFile:
                          pass
              for module in ("ultron/agents/orchestrator", "ultron/tools/_stubs", "mehir_android"):
                  assert any(module + ".py" in entry for entry in entries), module
              print("APK contains actual upstream agent, tool executor, and Android adapter.")
          PY
          unzip -l "$APK" | grep 'lib/arm64-v8a/liblkqwen.so'
          unzip -l "$APK" | grep 'lib/arm64-v8a/libsherpa-onnx-jni.so'
          for F in encoder.int8.onnx decoder.onnx joiner.int8.onnx command-encoder.int8.onnx command-decoder.onnx command-joiner.int8.onnx rnnlm.int8.onnx tokens.txt assistant-hotwords.txt SHA256SUMS.txt MODEL-LICENSE.txt MODEL-NOTICE.txt; do unzip -l "$APK" | grep "assets/seda/$F"; done
          if unzip -l "$APK" | grep -E 'libvosk.so|libmehirwhisper.so|assets/voice/whisper|assets/voice/vosk'; then echo "Retired voice engine leaked into APK"; exit 1; fi
          for F in duration_predictor.int8.onnx text_encoder.int8.onnx vector_estimator.int8.onnx vocoder.int8.onnx tts.json unicode_indexer.bin voice.bin MODEL-LICENSE.txt ENGINE-LICENSE.txt MODEL-NOTICE.txt; do unzip -l "$APK" | grep "assets/neural/$F"; done
          "$ANDROID_HOME/build-tools/35.0.0/apksigner" verify --verbose "$APK"
          "$ANDROID_HOME/build-tools/35.0.0/aapt" dump badging "$APK"
          mkdir -p dist
          cp "$APK" dist/MehirAI-0.9.9-playback-guard-preview.apk
          (cd dist && sha256sum *.apk > SHA256SUMS.txt)
      - uses: actions/upload-artifact@v4
        with:
          name: MehirAI-LKQwen-Q6-Android-ARM64
          path: dist/
          if-no-files-found: error
      - uses: actions/upload-artifact@v4
        if: always()
        with:
          name: MehirAI-Android-Lint
          path: app/build/reports/lint-results-debug.*
          if-no-files-found: warn
      - name: Publish verified-build preview (not device-tested)
        if: ${{ success() && github.ref == 'refs/heads/ultron-android-integration' && needs.live-model.result == 'success' && needs.wake-voice.result == 'success' }}
        env:
          GH_TOKEN: ${{ github.token }}
          GH_REPO: ${{ github.repository }}
          VOICE_RESULT: ${{ needs.wake-voice.result }}
        run: |
          TAG=v0.9.9-playback-guard-preview
          if gh release view "$TAG" >/dev/null 2>&1; then
            gh release upload "$TAG" dist/MehirAI-0.9.9-playback-guard-preview.apk dist/SHA256SUMS.txt --clobber
            gh release edit "$TAG" --notes "Both live Q6 model gates, synthetic native voice diagnostics, command regression tests, lint, build and APK signature passed. Default signed-in Android app access, opt-in advanced mail connection, first-permission request continuation, stricter unread evidence and expanded Turkish voice diagnostics. Physical POCO and account testing pending."
          else
            gh release create "$TAG" dist/MehirAI-0.9.9-playback-guard-preview.apk dist/SHA256SUMS.txt --target "$GITHUB_SHA" --title "Mehir AI Mobil 0.9.9 · Playback Guard Preview" --notes "Microphone samples are discarded during assistant playback, while responses are prepared, and for 500 ms after playback to prevent self-transcription. Fast wake commands have a short head start before the spoken greeting. Speaking over the assistant is not supported. Prior bulk selection features retained. Both live Q6 models, synthetic native voice diagnostics, command regression tests, lint, build and APK signature are required. Physical POCO and third-party account testing pending; prerelease." --prerelease
          fi

