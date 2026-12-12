package com.sourceai.sevz;

/** Live check from a computer (not in CI): real DuckDuckGo/Bing/Commons search + download. Usage: sh tests/r024/live.sh "tiger" */
public class R024Live {
    public static void main(String[] a) throws Exception {
        String q = a.length > 0 ? a[0] : "tiger";
        WebPics.Http http = new WebPics.UrlHttp(null);
        long t0 = System.currentTimeMillis();
        java.util.List<String> urls = WebPics.search(q, 12, http, l -> System.out.println("  log: " + l));
        System.out.println("candidates: " + urls.size() + " in " + (System.currentTimeMillis() - t0) + " ms");
        for (int i = 0; i < Math.min(5, urls.size()); i++) System.out.println("  " + urls.get(i));
        WebPics.Got g = WebPics.fetchFirst(urls, http, 6, l -> System.out.println("  log: " + l));
        if (g == null) { System.out.println("LIVE FAIL: no picture downloaded"); System.exit(1); }
        String name = WebPics.fileName(q, g.type, System.currentTimeMillis());
        java.nio.file.Files.write(java.nio.file.Paths.get(a.length > 1 ? a[1] : "/tmp", name), g.data);
        System.out.println("LIVE OK: " + g.type + " " + g.data.length + " bytes from " + WebPics.host(g.url) + " after " + g.tried + " tries -> " + name + " (" + (System.currentTimeMillis() - t0) + " ms total)");
    }
}
