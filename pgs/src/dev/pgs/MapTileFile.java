package dev.pgs;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

/** Optional disk cache: publish a complete tile atomically or leave the existing file alone. */
final class MapTileFile {
    private MapTileFile() {}
    static synchronized void replace(File target, byte[] bytes, int maxBytes) throws IOException {
        if (target == null || bytes == null || bytes.length == 0 || bytes.length > maxBytes)
            throw new IOException("Invalid tile data");
        File temporary = File.createTempFile("tile-", ".part", target.getAbsoluteFile().getParentFile());
        try {
            try(FileOutputStream out = new FileOutputStream(temporary)) {
                out.write(bytes);
            }
            // No destructive fallback. On a filesystem without atomic moves, skip the cache write.
            Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            temporary.delete();
        }
    }
}
