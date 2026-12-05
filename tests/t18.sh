. ./lib.sh
P=/data/local/tmp/sevz.part
D=files/models/Qwen3-1.7B-abliterated.Q4_K_M.gguf.part
$A logcat -c
echo "--- negative: corrupted partial file -> in-app resume -> checksum must reject"
$A push ../model-cache/bad.part $P >/dev/null && $A shell run-as com.sourceai.sevz sh -c "'mkdir -p files/models && cp $P $D'" && $A shell run-as com.sourceai.sevz ls -l files/models/
hook; sleep 6; setup "localdl"; wait_log "localdl (OK|FAILED)" 1800
$A shell run-as com.sourceai.sevz ls -l files/models/
echo "--- positive: good partial file -> in-app resume of the last 8 MB -> size + sha256 check"
$A push ../model-cache/good.part $P >/dev/null && $A shell run-as com.sourceai.sevz sh -c "'cp $P $D'" && $A shell rm $P
$A logcat -c
setup "localdl"; wait_log "localdl (OK|FAILED)" 1800
$A shell run-as com.sourceai.sevz ls -l files/models/
setup "localverify"; wait_log "localverify" 900
setup "localload"; wait_log "localload (OK|FAILED)" 1200
$A logcat -d -s SEVZ-TEST:I SEVZ-Net:* gsllm:* | grep -E "blocked host|model download host|localdl|localverify|localload|gsllm" > /workspace/sevz/test-shots/t18-local-log.txt
echo T18DONE
