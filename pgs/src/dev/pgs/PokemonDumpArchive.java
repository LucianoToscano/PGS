package dev.pgs;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** One archive publishes both formats together; does not include account identity or logs. */
final class PokemonDumpArchive {
    private PokemonDumpArchive(){}
    static void write(OutputStream out,List<PokemonDump.Entry> rows)throws IOException{
        try(ZipOutputStream zip=new ZipOutputStream(out)){
            zip.putNextEntry(new ZipEntry("pokemon-dump.json"));
            zip.write(PokemonDump.json(rows).getBytes(StandardCharsets.UTF_8));zip.closeEntry();
            zip.putNextEntry(new ZipEntry("pokemon-pvpoke.csv"));
            zip.write(PokemonDump.csv(rows).getBytes(StandardCharsets.UTF_8));zip.closeEntry();
        }
    }
}
