package com.sourceai.sevz;
public class Ask { public static void main(String[] a) {
    long t0 = System.currentTimeMillis();
    try { System.out.println("REPLY after " + (System.currentTimeMillis() - t0) + " ms: " + SevzCore.ask("127.0.0.1", 8080, a[0], 3000, Integer.parseInt(a[1]))); }
    catch (SevzCore.CoreError e) { System.out.println("ERROR after " + (System.currentTimeMillis() - t0) + " ms: " + e.getMessage()); }
}}
