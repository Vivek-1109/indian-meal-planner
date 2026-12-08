package com.indianmealplanner.optimization.service;

import com.google.ortools.Loader;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Idempotent loader for Google OR-Tools native JNI binaries.
 */
public final class OrToolsLoader {

    private static final AtomicBoolean LOADED = new AtomicBoolean(false);

    private OrToolsLoader() {
    }

    public static void ensureLoaded() {
        if (!LOADED.get()) {
            synchronized (OrToolsLoader.class) {
                if (!LOADED.get()) {
                    Loader.loadNativeLibraries();
                    LOADED.set(true);
                }
            }
        }
    }
}

