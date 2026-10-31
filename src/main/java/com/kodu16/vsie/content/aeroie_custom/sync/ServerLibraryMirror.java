package com.kodu16.vsie.content.aeroie_custom.sync;

import net.neoforged.fml.util.thread.EffectiveSide;
import java.nio.file.Path;

/** Connection-scoped client roots never replace local libraries or the integrated server's files. */
public final class ServerLibraryMirror {
    private static volatile Path directory, pack;
    private ServerLibraryMirror() { }
    public static Path root(String relative, Path local) {
        Path active = directory;
        return active != null && EffectiveSide.get().isClient() ? active.resolve(relative) : local;
    }
    public static Path pack() { return pack; }
    public static void activate(Path directory, Path zip) { ServerLibraryMirror.directory = directory; pack = zip; }
    public static void clear() { directory = null; pack = null; }
}
