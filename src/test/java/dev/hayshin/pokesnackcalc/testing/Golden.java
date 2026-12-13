package dev.hayshin.pokesnackcalc.testing;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Golden-file assertions. Expected output lives in src/test/resources/golden. Run the tests with
 * {@code UPDATE_GOLDEN=1} to (re)write the files after an intended behavior change.
 */
public final class Golden {
   private static final Path DIR = Path.of("src/test/resources/golden");

   private Golden() {
   }

   public static void assertMatches(String name, String actual) throws IOException {
      Path file = DIR.resolve(name + ".txt");
      if (System.getenv("UPDATE_GOLDEN") != null || !Files.exists(file)) {
         Files.createDirectories(DIR);
         Files.writeString(file, actual);
         return;
      }

      assertEquals(Files.readString(file), actual, "golden file " + file + " differs; rerun with UPDATE_GOLDEN=1 if intended");
   }
}
