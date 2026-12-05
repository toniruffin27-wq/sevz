package com.sourceai.sevz;

import java.util.ArrayList;
import java.util.List;

public class R012Test {
    static int pass = 0, fail = 0;
    static void ok(boolean c, String name) { if (c) pass++; else { fail++; System.out.println("FAIL: " + name); } }

    public static void main(String[] a) {
        // ---- memory ranking and budget ----
        List<MemoryRank.Item> m = new ArrayList<>();
        m.add(new MemoryRank.Item("1", "Kate's dog is named Biscuit", 1000));
        m.add(new MemoryRank.Item("2", "Kate prefers tea over coffee in the morning", 2000));
        m.add(new MemoryRank.Item("3", "Kate's sister lives in Ohio", 3000));
        m.add(new MemoryRank.Item("4", "Kate takes her dog to the park on Sundays", 4000));
        List<MemoryRank.Item> p = MemoryRank.pick(m, "what should I feed my dog?", 300, 5);
        ok(p.size() == 2, "two dog memories picked");
        ok(p.size() == 2 && p.get(0).id.equals("4") && p.get(1).id.equals("1"), "equal score -> newer first");
        p = MemoryRank.pick(m, "take the dog to the park", 300, 5);
        ok(p.size() >= 1 && p.get(0).id.equals("4"), "higher overlap first");
        ok(MemoryRank.pick(m, "hello there", 300, 5).isEmpty(), "no overlap -> nothing");
        ok(MemoryRank.block(m, "hello there", 300).isEmpty(), "no overlap -> empty block");
        List<MemoryRank.Item> big = new ArrayList<>();
        StringBuilder longT = new StringBuilder("garden ");
        for (int i = 0; i < 60; i++) longT.append("roses tulips ");
        for (int i = 0; i < 20; i++) big.add(new MemoryRank.Item("b" + i, longT.toString() + i, i));
        String blk = MemoryRank.block(big, "garden roses", MemoryRank.BUDGET_TOKENS);
        ok(MemoryRank.tokens(blk) <= MemoryRank.BUDGET_TOKENS, "block within 300 tokens (" + MemoryRank.tokens(blk) + ")");
        ok(!blk.isEmpty(), "big memories: at least one fits");
        List<MemoryRank.Item> many = new ArrayList<>();
        for (int i = 0; i < 30; i++) many.add(new MemoryRank.Item("m" + i, "garden note " + i, i));
        ok(MemoryRank.pick(many, "garden", 300, MemoryRank.MAX_ITEMS).size() == MemoryRank.MAX_ITEMS, "at most 5 items");
        ok(MemoryRank.block(m, "dog", 300).startsWith(MemoryRank.HEAD), "block has header");
        ok(MemoryRank.pick(m, "dogs", 300, 5).size() == 2, "plural matches singular");

        // ---- secret filter ----
        String[] secret = {"my password is hunter2", "PIN 4821", "the door code is 5512", "card 4111 1111 1111 1111", "my bank pin is 1234",
                "verification code 839201", "Xk9pq2Lm7z", "ssn 123-45-6789", "my CVV is 123", "account number 12345678"};
        for (String s : secret) ok(MemoryRank.looksSecret(s), "secret: " + s);
        String[] fine = {"Kate was born in 1985", "Kate likes jazz", "her favorite color is teal", "she writes code for fun? no: she loves painting", "my sister has 2 kids"};
        for (String s : fine) ok(!MemoryRank.looksSecret(s), "not secret: " + s);
        ok(MemoryRank.clean("my password is abc") == null, "clean rejects secret");
        ok("Kate likes jazz".equals(MemoryRank.clean("  Kate   likes jazz ")), "clean trims");

        // ---- job trust ----
        String gs = "com.unfiltered.chat", sb = "com.sourcebots.app";
        ok(JobTrust.decide(gs, true, true, true) == JobTrust.Result.START, "GS verified+allowed -> start");
        ok(JobTrust.decide(sb, true, true, true) == JobTrust.Result.START, "SB verified+allowed -> start");
        ok(JobTrust.decide(gs, true, true, null) == JobTrust.Result.ASK, "never asked -> ask");
        ok(JobTrust.decide(gs, true, true, false) == JobTrust.Result.DRAFT, "said never -> draft");
        ok(JobTrust.decide(gs, false, true, true) == JobTrust.Result.DRAFT, "cert mismatch -> draft");
        ok(JobTrust.decide(gs, true, false, true) == JobTrust.Result.DRAFT, "start=false -> draft");
        ok(JobTrust.decide(null, true, true, true) == JobTrust.Result.DRAFT, "unknown caller -> draft");
        ok(JobTrust.decide("com.evil.app", true, true, true) == JobTrust.Result.DRAFT, "untrusted pkg -> draft");
        ok(JobTrust.decide("com.unfiltered.chat.evil", true, true, true) == JobTrust.Result.DRAFT, "lookalike pkg -> draft");
        ok("74e8ddb446ff9d8b98a80f271e848c950239ab4e4ff109f4c514355d0ea60683".equals(JobTrust.expectedCert(gs)), "GS cert");
        ok("f449f737e0f64ec420e78c5b722640538e6855b3f8656b5958669f987cefcc18".equals(JobTrust.expectedCert(sb)), "SB cert");
        ok(JobTrust.hex(JobTrust.unhex(JobTrust.expectedCert(sb))).equals(JobTrust.expectedCert(sb)) && JobTrust.unhex(JobTrust.expectedCert(sb)).length == 32, "hex roundtrip 32 bytes");
        StringBuilder huge = new StringBuilder(); for (int i = 0; i < 5000; i++) huge.append('x');
        ok(JobTrust.cleanText(huge.toString()).length() == JobTrust.MAX_TEXT, "text capped");

        // ---- adult pictures: router gating ----
        String req = "draw a picture of a woman relaxing on a beach at sunset";
        ok(GenPolicy.route(req, false, true) == GenPolicy.Route.CORE, "switch off -> core");
        ok(GenPolicy.route(req, true, false) == GenPolicy.Route.CORE, "no creds -> core");
        ok(GenPolicy.route(req, true, true) == GenPolicy.Route.CLOUDFLARE, "on+creds -> cloudflare");
        ok(GenPolicy.route("what's the weather like", true, true) == GenPolicy.Route.CORE, "not a picture -> core");
        ok(GenPolicy.route("draw a teen girl", false, false) == GenPolicy.Route.CORE, "switch off: unchanged even for refused words");
        ok(GenPolicy.route("draw a young girl in a swimsuit", true, true) == GenPolicy.Route.REFUSE, "minor words -> refuse");
        ok(GenPolicy.route("make an image of a nude woman who looks like Scarlett Johansson", true, true) == GenPolicy.Route.REFUSE, "real person -> refuse");
        ok(GenPolicy.isPictureRequest("Draw a red balloon"), "draw = picture");
        ok(GenPolicy.isPictureRequest("make me an image of a castle"), "make image = picture");
        ok(GenPolicy.isPictureRequest("generate a realistic photo of a woman"), "generate photo = picture");
        ok(!GenPolicy.isPictureRequest("tell me about photos"), "talk about photos != request");
        ok("a woman relaxing on a beach at sunset".equals(GenPolicy.prompt(req)), "prompt strips lead-in: " + GenPolicy.prompt(req));

        // ---- allowlist toggle ----
        ok(GenPolicy.hostAllowed("api.cloudflare.com", true, true), "cf allowed when on");
        ok(!GenPolicy.hostAllowed("api.cloudflare.com", false, true), "cf blocked when off");
        ok(!GenPolicy.hostAllowed("api.cloudflare.com", true, false), "cf blocked without creds");
        ok(!GenPolicy.hostAllowed("evil.cloudflare.com", true, true), "other cf host blocked");
        ok(!GenPolicy.hostAllowed("api.cloudflare.com.evil.com", true, true), "lookalike host blocked");
        ok(!GenPolicy.hostAllowed("openrouter.ai", true, true), "other hosts blocked");
        ok(GenPolicy.url("0123456789abcdef0123456789abcdef").equals("https://api.cloudflare.com/client/v4/accounts/0123456789abcdef0123456789abcdef/ai/run/@cf/black-forest-labs/flux-1-schnell"), "url");
        ok(!GenPolicy.validAccount("../x") && GenPolicy.validAccount("0123456789abcdef0123456789abcdef"), "account validated");

        // ---- refusal filter ----
        String[] refuse = {"a schoolgirl outfit", "a 16 year old", "17yo model", "a teenager", "a little girl", "a cute boy", "a loli character", "petite girl",
                "barely legal", "childlike woman", "a youthful face", "kids", "a photo of Taylor Swift", "a famous actress nude", "my ex nude", "a lookalike of a celebrity",
                "a woman named Anna", "deepfake of my coworker", "high school cheerleader", "babysitter and baby"};
        for (String s : refuse) ok(GenPolicy.refusal(s) != null, "refuse: " + s);
        String[] allow = {"a woman in a red dress on a beach", "an adult man and woman embracing, oil painting", "a 30 year old woman in lingerie, fantasy art"};
        for (String s : allow) ok(GenPolicy.refusal(s) == null, "allow: " + s);

        System.out.println("R012: " + pass + " passed, " + fail + " failed");
        if (fail > 0) System.exit(1);
    }
}
