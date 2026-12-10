package com.cscommander;

import javafx.application.Platform;
import javafx.scene.media.Media;
import javafx.scene.media.MediaPlayer;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.Clip;
import java.awt.Toolkit;
import java.io.InputStream;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/**
 * Plays the notification sound for completed background operations.
 *
 * <p>The preferred sound is the bundled {@code /boing.mp3}. If it cannot be
 * played (for example because the system has no audio device), a short
 * generated tone is used as a fallback. The bundled sound is copied to a
 * temporary file when the application runs from a JAR so JavaFX media can
 * always open it as a regular file.</p>
 */
final class SoundPlayer {

    private static final String BUNDLED_SOUND = "/boing.mp3";
    private static final Path USER_SOUND = Path.of(
            System.getProperty("user.home", ""), "Downloads", "boing.mp3");

    private static volatile String cachedMediaUri;

    private SoundPlayer() {
    }

    /** Plays the notification sound without blocking the calling thread. */
    static void notifySuccess() {
        try {
            Platform.runLater(SoundPlayer::playNotification);
        } catch (IllegalStateException ex) {
            playFallbackTone();
        }
    }

    private static void playNotification() {
        try {
            String uri = mediaUri();
            if (uri == null) {
                playFallbackTone();
                return;
            }
            MediaPlayer player = new MediaPlayer(new Media(uri));
            player.setOnEndOfMedia(() -> {
                player.stop();
                player.dispose();
            });
            player.setOnError(player::dispose);
            player.play();
        } catch (Exception ex) {
            playFallbackTone();
        }
    }

    private static String mediaUri() {
        String cached = cachedMediaUri;
        if (cached != null) return cached;

        URL bundled = SoundPlayer.class.getResource(BUNDLED_SOUND);
        if (bundled != null) {
            try {
                if ("file".equalsIgnoreCase(bundled.getProtocol())) {
                    cached = Path.of(bundled.toURI()).toUri().toString();
                } else {
                    Path temp = Files.createTempFile("cscommander-boing-", ".mp3");
                    temp.toFile().deleteOnExit();
                    try (InputStream input = bundled.openStream()) {
                        Files.copy(input, temp, StandardCopyOption.REPLACE_EXISTING);
                    }
                    cached = temp.toUri().toString();
                }
                cachedMediaUri = cached;
                return cached;
            } catch (Exception ignored) {
                // Fall through to the user's Downloads copy.
            }
        }

        if (Files.isRegularFile(USER_SOUND)) {
            cached = USER_SOUND.toUri().toString();
            cachedMediaUri = cached;
            return cached;
        }
        return null;
    }

    private static void playFallbackTone() {
        Thread thread = new Thread(SoundPlayer::playDing, "notification-sound");
        thread.setDaemon(true);
        thread.start();
    }

    private static void playDing() {
        try {
            playTone(880.0, 130);
            Thread.sleep(60);
            playTone(1174.7, 170);
        } catch (Exception ex) {
            fallbackBeep();
        }
    }

    private static void playTone(double frequency, int durationMs) throws Exception {
        float sampleRate = 44100f;
        int samples = Math.max(1, (int) (sampleRate * durationMs / 1000.0));
        byte[] data = new byte[samples];
        double fadeSamples = sampleRate * 0.008;
        for (int i = 0; i < samples; i++) {
            double angle = 2.0 * Math.PI * frequency * i / sampleRate;
            double envelope = Math.min(1.0, Math.min(i / fadeSamples, (samples - i) / fadeSamples));
            data[i] = (byte) (Math.sin(angle) * 90 * envelope);
        }
        AudioFormat format = new AudioFormat(sampleRate, 8, 1, true, false);
        try (Clip clip = AudioSystem.getClip()) {
            clip.open(format, data, 0, data.length);
            clip.start();
            Thread.sleep(durationMs + 40L);
        }
    }

    private static void fallbackBeep() {
        try {
            Toolkit.getDefaultToolkit().beep();
        } catch (Exception ignored) {
            // Nothing else we can do; the notification is best-effort only.
        }
        try {
            new ProcessBuilder("powershell.exe", "-NoProfile", "-Command",
                    "[System.Media.SystemSounds]::Asterisk.Play()")
                    .redirectErrorStream(true)
                    .start();
        } catch (Exception ignored) {
            // No shell available - stay silent.
        }
    }
}
