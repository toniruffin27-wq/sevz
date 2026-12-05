. ./lib.sh
uit() { python3 -c "import drive,sys; drive.tap(sys.argv[1])" "$1"; }
sfind() { python3 -c "import drive,sys; drive.sfind(sys.argv[1])" "$1"; }
settings() { $A shell am start -n com.sourceai.sevz/.MainActivity >/dev/null; sleep 5; $A shell input tap 943 146; sleep 8; sfind "＋ Add a model"; sleep 1; }
$A install -r ../app/build/outputs/apk/debug/app-debug.apk
$A logcat -c
hook; sleep 8; setup "svcstop"; sleep 2
echo "--- add OpenRouter model"
settings; shot 200-brain-add-delete-buttons
uit "＋ Add a model"; sleep 3; shot 201-add-model-choice
uit "OpenRouter model (by its id)"; sleep 3; uit "e.g. meta-llama*"; sleep 1
$A shell input text "meta-llama/llama-3.3-70b-instruct:free"; sleep 2; shot 202-add-openrouter-id
uit "Add"; sleep 4; shot 203-added-openrouter
uit "Model:*"; sleep 3; shot 204-picker-shows-added-openrouter; $A shell input keyevent 4; sleep 2
echo "--- add on-device GGUF"
sfind "＋ Add a model"; uit "＋ Add a model"; sleep 3; uit "On-device model (GGUF file from Hugging Face)"; sleep 3
uit "https://huggingface.co/…/resolve/main/model.gguf"; sleep 1
$A shell input text "https://huggingface.co/ggml-org/models/resolve/main/tinyllamas/stories260K.gguf"; sleep 1
uit "sha256 (optional, 64 hex characters)"; sleep 1
$A shell input text "270cba1bd5109f42d03350f60406024560464db173c0e387d91f0426d3bd256d"; sleep 2; shot 205-add-gguf-url-sha
uit "Add and download"; sleep 2; shot 206-gguf-downloading
wait_log "download: size" 120; sleep 4; shot 207-gguf-downloaded-selected
$A shell run-as com.sourceai.sevz ls -l files/models
sfind "Model:*"; uit "Model:*"; sleep 3; shot 208-picker-shows-gguf; $A shell input keyevent 4; sleep 2
echo "--- delete the GGUF (file removed)"
sfind "－ Delete a model"; uit "－ Delete a model"; sleep 3; shot 209-delete-list
uit "On-device: stories260K.gguf*"; sleep 3; shot 210-delete-confirm-gguf
uit "Delete"; sleep 4; shot 211-deleted-gguf-freed
$A shell run-as com.sourceai.sevz ls -l files/models
echo "--- delete the OpenRouter model"
sfind "－ Delete a model"; uit "－ Delete a model"; sleep 3; uit "meta-llama/llama-3.3-70b-instruct:free*"; sleep 3; shot 212-delete-confirm-openrouter
uit "Delete"; sleep 4
sfind "Model:*"; uit "Model:*"; sleep 3; shot 213-picker-after-deletes; $A shell input keyevent 4
$A logcat -d -s SEVZ-TEST:I SEVZ-Net:I | grep -E "models:|download|toast|host allowed" > /workspace/sevz/test-shots/t21-models-log.txt
echo T21DONE
