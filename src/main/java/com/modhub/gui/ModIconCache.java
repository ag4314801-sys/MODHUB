package com.modhub.gui;

import com.modhub.ModHubClient;
import com.modhub.api.HttpClientUtil;
import com.modhub.model.InstalledModFile;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.util.Identifier;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class ModIconCache {
    private static final int MAX_ICON_SIZE = 64;
    private static final int MAX_REMOTE_IMAGE_BYTES = 4 * 1024 * 1024; // 4 MB safety cap

    private static final ConcurrentHashMap<String, Identifier> LOADED_ICONS =
            new ConcurrentHashMap<String, Identifier>();
    private static final Set<String> IN_FLIGHT_KEYS = ConcurrentHashMap.newKeySet();
    private static final Set<String> FAILED_KEYS = ConcurrentHashMap.newKeySet();
    private static final AtomicInteger TEXTURE_COUNTER = new AtomicInteger(0);

    private static final ExecutorService LOADER_EXECUTOR = Executors.newFixedThreadPool(3, new ThreadFactory() {
        private final AtomicInteger threadNum = new AtomicInteger(1);

        @Override
        public Thread newThread(Runnable r) {
            Thread t = new Thread(r, "ModHub-IconLoader-" + threadNum.getAndIncrement());
            t.setDaemon(true);
            return t;
        }
    });

    private ModIconCache() {
    }

    public static Identifier getOrLoadRemoteIcon(final String iconUrl) {
        if (iconUrl == null || iconUrl.trim().isEmpty()) {
            return null;
        }
        final String key = iconUrl.trim();
        Identifier cached = LOADED_ICONS.get(key);
        if (cached != null) {
            return cached;
        }
        if (FAILED_KEYS.contains(key) || !IN_FLIGHT_KEYS.add(key)) {
            return null;
        }

        LOADER_EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    byte[] rawBytes = HttpClientUtil.downloadBytes(key, MAX_REMOTE_IMAGE_BYTES);
                    NativeImage nativeImage = decodeAndScaleToNativeImage(rawBytes);
                    if (nativeImage == null) {
                        FAILED_KEYS.add(key);
                        IN_FLIGHT_KEYS.remove(key);
                        return;
                    }
                    registerOnRenderThread(key, nativeImage);
                } catch (Exception e) {
                    ModHubClient.LOGGER.debug("Failed to fetch remote icon {}: {}", key, e.getMessage());
                    FAILED_KEYS.add(key);
                    IN_FLIGHT_KEYS.remove(key);
                }
            }
        });
        return null;
    }

    public static Identifier getOrLoadLocalJarIcon(final InstalledModFile modFile) {
        if (modFile == null) {
            return null;
        }
        final String entryPath = modFile.getIconEntryPath();
        if (entryPath == null || entryPath.isEmpty()) {
            return null;
        }
        final String key = modFile.getIconCacheKey();
        if (key.isEmpty()) {
            return null;
        }

        Identifier cached = LOADED_ICONS.get(key);
        if (cached != null) {
            return cached;
        }
        if (FAILED_KEYS.contains(key) || !IN_FLIGHT_KEYS.add(key)) {
            return null;
        }

        final Path jarPath = modFile.getPath();
        LOADER_EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (!Files.isRegularFile(jarPath)) {
                        FAILED_KEYS.add(key);
                        IN_FLIGHT_KEYS.remove(key);
                        return;
                    }
                    byte[] rawBytes = readZipEntryBytes(jarPath, entryPath);
                    if (rawBytes == null || rawBytes.length == 0) {
                        FAILED_KEYS.add(key);
                        IN_FLIGHT_KEYS.remove(key);
                        return;
                    }
                    NativeImage nativeImage = decodeAndScaleToNativeImage(rawBytes);
                    if (nativeImage == null) {
                        FAILED_KEYS.add(key);
                        IN_FLIGHT_KEYS.remove(key);
                        return;
                    }
                    registerOnRenderThread(key, nativeImage);
                } catch (Exception e) {
                    ModHubClient.LOGGER.debug("Failed to extract JAR icon {} from {}: {}",
                            entryPath, jarPath.getFileName(), e.getMessage());
                    FAILED_KEYS.add(key);
                    IN_FLIGHT_KEYS.remove(key);
                }
            }
        });
        return null;
    }

    private static void registerOnRenderThread(final String cacheKey, final NativeImage nativeImage) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client == null) {
            nativeImage.close();
            IN_FLIGHT_KEYS.remove(cacheKey);
            return;
        }

        client.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    if (LOADED_ICONS.containsKey(cacheKey)) {
                        nativeImage.close();
                        return;
                    }
                    NativeImageBackedTexture texture = new NativeImageBackedTexture(nativeImage);
                    String prefix = "modhub_icon_" + TEXTURE_COUNTER.incrementAndGet();
                    Identifier id = client.getTextureManager().registerDynamicTexture(prefix, texture);
                    LOADED_ICONS.put(cacheKey, id);
                } catch (Exception e) {
                    ModHubClient.LOGGER.debug("Failed to register dynamic icon texture for {}: {}",
                            cacheKey, e.getMessage());
                    nativeImage.close();
                    FAILED_KEYS.add(cacheKey);
                } finally {
                    IN_FLIGHT_KEYS.remove(cacheKey);
                }
            }
        });
    }

    private static NativeImage decodeAndScaleToNativeImage(byte[] rawBytes) throws IOException {
        if (rawBytes == null || rawBytes.length == 0) {
            return null;
        }

        // Decode PNG/JPG/GIF/BMP via ImageIO so JPGs and indexed/non-RGBA PNGs convert reliably
        BufferedImage decoded = null;
        try {
            decoded = ImageIO.read(new ByteArrayInputStream(rawBytes));
        } catch (Exception ignored) {
        }

        if (decoded == null) {
            // Fallback: try direct NativeImage.read for PNGs ImageIO could not parse
            try (InputStream fallbackIn = new ByteArrayInputStream(rawBytes)) {
                return NativeImage.read(fallbackIn);
            } catch (Exception e) {
                return null;
            }
        }

        int srcW = decoded.getWidth();
        int srcH = decoded.getHeight();
        if (srcW <= 0 || srcH <= 0) {
            return null;
        }

        int targetW = srcW;
        int targetH = srcH;
        if (srcW > MAX_ICON_SIZE || srcH > MAX_ICON_SIZE) {
            double scale = Math.min((double) MAX_ICON_SIZE / (double) srcW, (double) MAX_ICON_SIZE / (double) srcH);
            targetW = Math.max(1, (int) Math.round(srcW * scale));
            targetH = Math.max(1, (int) Math.round(srcH * scale));
        }

        BufferedImage rgba = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2d = rgba.createGraphics();
        try {
            g2d.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2d.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g2d.drawImage(decoded, 0, 0, targetW, targetH, null);
        } finally {
            g2d.dispose();
        }

        ByteArrayOutputStream pngOut = new ByteArrayOutputStream();
        ImageIO.write(rgba, "png", pngOut);
        try (InputStream pngIn = new ByteArrayInputStream(pngOut.toByteArray())) {
            return NativeImage.read(pngIn);
        }
    }

    private static byte[] readZipEntryBytes(Path jarPath, String entryPath) throws IOException {
        try (ZipFile zip = new ZipFile(jarPath.toFile())) {
            ZipEntry entry = zip.getEntry(entryPath);
            if (entry == null) {
                return null;
            }
            try (InputStream in = zip.getInputStream(entry);
                 ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int read;
                int total = 0;
                while ((read = in.read(buffer)) != -1) {
                    total += read;
                    if (total > MAX_REMOTE_IMAGE_BYTES) {
                        return null;
                    }
                    out.write(buffer, 0, read);
                }
                return out.toByteArray();
            }
        }
    }
}
