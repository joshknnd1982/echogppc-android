package android.content.res;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/** Assets come from a folder on disk. */
public class AssetManager {
	public static File folder = new File("roms");

	public InputStream open(String name) throws IOException {
		return new FileInputStream(new File(folder, name));
	}
}
