package com.cscommander;

import com.sun.jna.Function;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import com.sun.jna.WString;

import java.awt.Component;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;

/** Small JNA bridge to the separately installed or optionally bundled libVLC runtime. */
final class LibVlcPlayer implements AutoCloseable {
    private final LibVlc api;
    private final Pointer instance;
    private final Pointer media;
    private final Pointer player;
    private boolean closed;

    private LibVlcPlayer(LibVlc api, Pointer instance, Pointer media, Pointer player) {
        this.api = api;
        this.instance = instance;
        this.media = media;
        this.player = player;
    }

    static boolean isAvailable() {
        return findVlcDirectory() != null;
    }

    static LibVlcPlayer create(Path file, Component videoSurface) throws Exception {
        Path vlcDirectory = findVlcDirectory();
        if (vlcDirectory == null) {
            throw new IOException("Das optionale VLC-Medienpaket ist nicht installiert. "
                    + "Installiere CsCommander erneut und aktiviere die AVI/MPEG-Medienunterstützung.");
        }

        String pluginPath = vlcDirectory.resolve("plugins").toAbsolutePath().toString();
        if (!Files.isDirectory(Path.of(pluginPath))) {
            throw new IOException("Der VLC-Pluginordner fehlt: " + pluginPath);
        }

        // Make libvlc.dll and its sibling native DLLs discoverable before JNA loads it.
        System.setProperty("jna.library.path", vlcDirectory.toString());
        NativeLibrary.addSearchPath("libvlc", vlcDirectory.toString());
        addWindowsDllDirectory(vlcDirectory);
        LibVlc api = Native.load("libvlc", LibVlc.class,
                Map.of(Library.OPTION_STRING_ENCODING, "UTF-8"));

        String[] options = {"--ignore-config", "--no-video-title-show", "--plugin-path=" + pluginPath};
        Pointer instance = api.libvlc_new(options.length, options);
        if (instance == null) throw new IOException("libVLC konnte nicht initialisiert werden.");

        Pointer media = api.libvlc_media_new_path(instance, file.toAbsolutePath().toString());
        if (media == null) {
            api.libvlc_release(instance);
            throw new IOException("libVLC konnte die Videodatei nicht öffnen.");
        }

        Pointer player = api.libvlc_media_player_new_from_media(media);
        if (player == null) {
            api.libvlc_media_release(media);
            api.libvlc_release(instance);
            throw new IOException("libVLC konnte keinen Videoplayer erstellen.");
        }

        AtomicReference<Pointer> hwndReference = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> hwndReference.set(Native.getComponentPointer(videoSurface)));
        Pointer hwnd = hwndReference.get();
        if (hwnd == null) {
            api.libvlc_media_player_release(player);
            api.libvlc_media_release(media);
            api.libvlc_release(instance);
            throw new IOException("Das Videoanzeigefenster konnte nicht initialisiert werden.");
        }
        api.libvlc_media_player_set_hwnd(player, hwnd);
        return new LibVlcPlayer(api, instance, media, player);
    }

    boolean play() {
        return !closed && api.libvlc_media_player_play(player) == 0;
    }

    void pause() {
        if (!closed) api.libvlc_media_player_set_pause(player, 1);
    }

    void stop() {
        if (!closed) api.libvlc_media_player_stop(player);
    }

    boolean isPlaying() {
        return !closed && api.libvlc_media_player_is_playing(player) != 0;
    }

    @Override public void close() {
        if (closed) return;
        closed = true;
        api.libvlc_media_player_stop(player);
        api.libvlc_media_player_release(player);
        api.libvlc_media_release(media);
        api.libvlc_release(instance);
    }

    private static Path findVlcDirectory() {
        List<Path> candidates = new ArrayList<>();
        String override = System.getenv("CSCOMMANDER_VLC_HOME");
        if (override != null && !override.isBlank()) candidates.add(Path.of(override));

        try {
            Path codeLocation = Path.of(LibVlcPlayer.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI()).toAbsolutePath();
            Path base = Files.isDirectory(codeLocation) ? codeLocation : codeLocation.getParent();
            if (base != null) {
                candidates.add(base.resolve("vlc"));
                if (base.getParent() != null) candidates.add(base.getParent().resolve("vlc"));
            }
        } catch (Exception ignored) { }

        String programFiles = System.getenv("ProgramFiles");
        if (programFiles != null) candidates.add(Path.of(programFiles, "VideoLAN", "VLC"));
        String programFilesX86 = System.getenv("ProgramFiles(x86)");
        if (programFilesX86 != null) candidates.add(Path.of(programFilesX86, "VideoLAN", "VLC"));

        for (Path candidate : candidates) {
            if (Files.isRegularFile(candidate.resolve("libvlc.dll"))
                    && Files.isDirectory(candidate.resolve("plugins"))) return candidate;
        }
        return null;
    }

    private static void addWindowsDllDirectory(Path directory) {
        if (!System.getProperty("os.name", "").toLowerCase().contains("win")) return;
        try {
            NativeLibrary kernel32 = NativeLibrary.getInstance("kernel32");
            Function setDllDirectory = kernel32.getFunction("SetDllDirectoryW");
            setDllDirectory.invokeInt(new Object[]{new WString(directory.toAbsolutePath().toString())});
        } catch (RuntimeException ignored) { }
    }

    private interface LibVlc extends Library {
        Pointer libvlc_new(int argc, String[] argv);
        void libvlc_release(Pointer instance);
        Pointer libvlc_media_new_path(Pointer instance, String path);
        void libvlc_media_release(Pointer media);
        Pointer libvlc_media_player_new_from_media(Pointer media);
        void libvlc_media_player_release(Pointer player);
        void libvlc_media_player_set_hwnd(Pointer player, Pointer drawable);
        int libvlc_media_player_play(Pointer player);
        void libvlc_media_player_set_pause(Pointer player, int pause);
        void libvlc_media_player_stop(Pointer player);
        int libvlc_media_player_is_playing(Pointer player);
    }
}
