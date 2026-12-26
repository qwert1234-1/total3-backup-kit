package com.clip.button;

import java.util.*;

/** Host test with a fake clock: java com.clip.button.PressDetectorTest */
public class PressDetectorTest implements PressDetector.Host {
    final TreeMap<Integer, Runnable> timers = new TreeMap<>();
    final Set<String> wanted = new HashSet<>();
    final List<String> fired = new ArrayList<>();
    final PressDetector d = new PressDetector(this);
    int now;

    PressDetectorTest(String... w) { wanted.addAll(Arrays.asList(w)); }
    public void later(Runnable r, int ms) { timers.put(now + ms, r); }
    public void cancel(Runnable r) { timers.values().removeIf(x -> x == r); }
    public boolean wants(String p) { return wanted.contains(p); }
    public void fire(String p) { fired.add(p + "@" + now); }

    void to(int t) {
        while (!timers.isEmpty() && timers.firstKey() <= t) {
            now = timers.firstKey();
            timers.pollFirstEntry().getValue().run();
        }
        now = t;
    }
    PressDetectorTest press(int at, int until) { to(at); d.down(at); to(until); d.up(false); return this; }
    void expect(String... want) {
        to(now + 5000);
        if (!fired.equals(Arrays.asList(want))) throw new AssertionError(fired + " != " + Arrays.asList(want));
    }

    public static void main(String[] a) {
        new PressDetectorTest("short").press(0, 100).expect("short@100");                         // no waiting
        new PressDetectorTest("short").press(0, 100).press(200, 300).expect("short@100", "short@300");
        new PressDetectorTest("short").press(0, 2000).expect("short@2000");                       // no long action set
        new PressDetectorTest("short", "long").press(0, 2000).expect("long@500");                 // fires while held
        new PressDetectorTest("short", "double").press(0, 100).expect("short@400");
        new PressDetectorTest("short", "double").press(0, 100).press(200, 300).expect("double@300");
        new PressDetectorTest("short", "double").press(0, 100).press(500, 600).expect("short@400", "short@900");
        new PressDetectorTest("short", "long", "double").press(0, 100).press(200, 900).expect("long@700");
        PressDetectorTest t = new PressDetectorTest("short", "long");                             // key repeat
        t.d.down(0); t.to(50); t.d.down(0); t.to(100); t.d.up(false); t.expect("short@100");
        t = new PressDetectorTest("short");                                                       // canceled press
        t.d.down(0); t.to(50); t.d.up(true); t.expect();
        t = new PressDetectorTest("short");                                                       // lost release
        t.d.down(0); t.press(3000, 3100).expect("short@3100");
        t = new PressDetectorTest("short", "long");                                               // same, soon after
        t.d.down(0); t.press(300, 700).expect("short@700");
        System.out.println("PressDetector: 12 checks OK");
    }
}
