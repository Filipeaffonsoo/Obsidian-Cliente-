package net.kdt.pojavlaunch.obsidian;

import android.app.ActivityManager;
import android.content.Context;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Ponte pro nucleo Rust do Obsidian Cliente (libobsidian_core.so).
 *
 * O nucleo calcula a recomendacao de otimizacao e valida o options.txt.
 * Ele nao roda o jogo nem aumenta FPS sozinho: quem roda o Minecraft
 * continua sendo o motor Java do Pojav.
 *
 * Se a lib nativa faltar no APK, usa o mesmo calculo em Java aqui embaixo.
 * Nunca quebra o launcher.
 */
public final class ObsidianCore {
    private static final boolean NATIVE_LOADED;

    static {
        boolean loaded;
        try {
            System.loadLibrary("obsidian_core");
            loaded = true;
        } catch (Throwable t) {
            loaded = false;
        }
        NATIVE_LOADED = loaded;
    }

    private ObsidianCore() {
    }

    public static boolean isNativeLoaded() {
        return NATIVE_LOADED;
    }

    /** Recomendacao de otimizacao para o aparelho. */
    public static final class Recommendation {
        public final int renderDistance;
        public final int resolutionPercent;
        public final int ramAllocMb;
        /** 0 = graficos rapidos (Fast), 1 = bonitos (Fancy). */
        public final int graphicsMode;
        public final int targetFps;

        Recommendation(int renderDistance, int resolutionPercent, int ramAllocMb,
                       int graphicsMode, int targetFps) {
            this.renderDistance = renderDistance;
            this.resolutionPercent = resolutionPercent;
            this.ramAllocMb = ramAllocMb;
            this.graphicsMode = graphicsMode;
            this.targetFps = targetFps;
        }
    }

    private static native long nativeRecommend(int totalRamMb, int cpuCores);

    private static native int nativeLightnessScore(int ramAllocMb, int renderDistance,
                                                   int resolutionPercent, int targetFps);

    private static native int nativeValidateOptions(String content);

    /** RAM total do aparelho em MB, ou 0 se nao der pra ler. */
    public static int totalRamMb(Context context) {
        try {
            ActivityManager am = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo();
            am.getMemoryInfo(info);
            return (int) (info.totalMem / (1024 * 1024));
        } catch (Throwable t) {
            return 0;
        }
    }

    public static Recommendation recommend(Context context) {
        int ramMb = totalRamMb(context);
        int cores = Runtime.getRuntime().availableProcessors();
        if (NATIVE_LOADED) {
            try {
                long packed = nativeRecommend(ramMb, cores);
                return new Recommendation(
                        (int) (packed & 0xff),
                        (int) ((packed >> 8) & 0xff),
                        (int) ((packed >> 16) & 0xffff),
                        (int) ((packed >> 32) & 0xff),
                        (int) ((packed >> 40) & 0xffff));
            } catch (Throwable t) {
                // cai pro calculo em Java
            }
        }
        return recommendJava(ramMb, cores);
    }

    /** Mesmo calculo do Rust, pra quando a lib nativa nao esta no APK. */
    static Recommendation recommendJava(int totalRamMb, int cpuCores) {
        int render, resolution, alloc, graphics, fps;
        if (totalRamMb <= 4500) {
            render = 4; resolution = 60; alloc = 1024; graphics = 0; fps = 60;
        } else if (totalRamMb <= 6500) {
            render = 6; resolution = 70; alloc = 2048; graphics = 0; fps = 60;
        } else if (totalRamMb <= 8500) {
            render = 8; resolution = 85; alloc = 3072; graphics = 1; fps = 90;
        } else {
            render = 12; resolution = 100; alloc = 4096; graphics = 1; fps = 120;
        }
        if (cpuCores > 0 && cpuCores <= 4) {
            render = Math.max(4, render - 1);
            resolution = Math.max(50, resolution - 10);
        }
        if (totalRamMb > 0) {
            alloc = Math.max(512, Math.min(alloc, totalRamMb / 2));
        }
        return new Recommendation(render, resolution, alloc, graphics, fps);
    }

    /** Nota de leveza 0-100 da recomendacao. */
    public static int lightnessScore(Recommendation rec) {
        if (NATIVE_LOADED) {
            try {
                return nativeLightnessScore(rec.ramAllocMb, rec.renderDistance,
                        rec.resolutionPercent, rec.targetFps);
            } catch (Throwable t) {
                // cai pro calculo em Java
            }
        }
        double score = 100.0;
        score -= Math.max(0, rec.renderDistance - 4) * 3.0;
        score -= Math.max(0, rec.resolutionPercent - 50) * 0.5;
        score -= Math.max(0, rec.targetFps - 60) * 0.2;
        if (rec.ramAllocMb > 2048) score -= (rec.ramAllocMb - 2048) / 128.0;
        return (int) Math.max(0, Math.min(100, score));
    }

    /**
     * Aplica a recomendacao no options.txt da instancia, mantendo as
     * outras linhas que ja existiam. Retorna true se gravou.
     */
    public static boolean applyToOptions(File gameDir, Recommendation rec) {
        if (gameDir == null) return false;
        File optionsFile = new File(gameDir, "options.txt");
        Map<String, String> entries = new LinkedHashMap<>();
        try {
            if (optionsFile.isFile()) {
                String current = new String(Files.readAllBytes(optionsFile.toPath()),
                        StandardCharsets.UTF_8);
                if (NATIVE_LOADED) {
                    try {
                        if (nativeValidateOptions(current) < 0 && !current.trim().isEmpty()) {
                            return false;
                        }
                    } catch (Throwable t) {
                        // validacao e opcional, segue sem ela
                    }
                }
                for (String line : current.split("\n")) {
                    int sep = line.indexOf(':');
                    if (sep > 0) {
                        entries.put(line.substring(0, sep).trim(),
                                line.substring(sep + 1).trim());
                    }
                }
            }
            entries.put("renderDistance", String.valueOf(rec.renderDistance));
            entries.put("simulationDistance", String.valueOf(Math.min(rec.renderDistance, 6)));
            entries.put("maxFps", String.valueOf(rec.targetFps));
            entries.put("fancyGraphics", rec.graphicsMode == 1 ? "true" : "false");
            entries.put("particles", rec.graphicsMode == 1 ? "1" : "2");
            entries.put("renderClouds", rec.graphicsMode == 1 ? "true" : "false");
            entries.put("entityShadows", rec.graphicsMode == 1 ? "true" : "false");
            entries.put("ao", rec.graphicsMode == 1 ? "2" : "0");
            entries.put("clouds", rec.graphicsMode == 1 ? "true" : "false");
            entries.put("biomeBlendRadius", rec.graphicsMode == 1 ? "2" : "0");
            entries.put("mipmapLevels", rec.graphicsMode == 1 ? "4" : "0");
            entries.put("entityDistanceScaling", rec.graphicsMode == 1 ? "1.0" : "0.5");

            StringBuilder out = new StringBuilder();
            for (Map.Entry<String, String> e : entries.entrySet()) {
                out.append(e.getKey()).append(':').append(e.getValue()).append('\n');
            }
            if (!gameDir.isDirectory() && !gameDir.mkdirs()) return false;
            Files.write(optionsFile.toPath(), out.toString().getBytes(StandardCharsets.UTF_8));
            return true;
        } catch (IOException | RuntimeException e) {
            return false;
        }
    }
}
