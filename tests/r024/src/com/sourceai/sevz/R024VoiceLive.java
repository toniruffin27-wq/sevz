package com.sourceai.sevz;

/** Live: the Java client Sevz uses, against the real source_voice.py (Kokoro-82M). */
public class R024VoiceLive {
    public static void main(String[] a) throws Exception {
        if (!SourceVoice.available()) { System.out.println("VOICE LIVE FAIL: Source Voice not running on " + SourceVoice.base()); System.exit(1); }
        System.out.println("engine: " + SourceVoice.engine());
        String[] voices = {SourceVoice.VOICE_SOFT, SourceVoice.VOICE_GENT, SourceVoice.VOICE_LADY};
        for (String v : voices) {
            long t0 = System.currentTimeMillis();
            byte[] wav = SourceVoice.synth("Good evening, Kate. Everything is in order, and I'm right here when you need me.", v, 1.0f);
            long ms = System.currentTimeMillis() - t0;
            VoiceText.Wav w = VoiceText.parseWav(wav);
            byte[] pcm = VoiceText.smoothPcm(wav, w, 200, 70, 6);
            double secs = pcm.length / 2.0 / w.rate;
            System.out.println("VOICE LIVE OK: " + v + " " + wav.length + " bytes, " + w.rate + " Hz, " + String.format("%.2f", secs) + " s of speech after trim, made in " + ms + " ms (real-time factor " + String.format("%.2f", ms / 1000.0 / secs) + ")");
        }
    }
}
