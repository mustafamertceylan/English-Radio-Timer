package com.example.radio_timer;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Paylaşımlı executor'lar: tek thread'li disk (sıra korunur) ve 2 thread'li ağ. */
public final class AppExecutors {
    private static final ExecutorService DISK_IO = Executors.newSingleThreadExecutor();
    private static final ExecutorService NETWORK_IO = Executors.newFixedThreadPool(2);

    private AppExecutors() {}

    /** Tüm Room ve dosya okuma/yazmaları. */
    public static ExecutorService diskIO() {
        return DISK_IO;
    }

    /** HTTP istekleri (feed, transkript sayfası). Disk işi burada yapılmaz. */
    public static ExecutorService networkIO() {
        return NETWORK_IO;
    }
}
