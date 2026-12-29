import java.awt.image.BufferedImage;
import java.nio.file.Path;
import javax.imageio.ImageIO;

/** Compare actor regions from two isolated launches. No files are written. */
public final class CompareScene {
	// Calibrated on the standard 854x480 launch. Ignore cloud animation and unrelated particles.
	private static final int[][] CROPS = {
			{200, 121, 327, 346}, {366, 124, 492, 398},
			{516, 115, 628, 346}, {648, 115, 816, 344}};
	private static final String[] STAGES = {"initial", "converted", "flipped", "reloaded", "vanilla"};

	public static void main(String[] args) throws Exception {
		if (args.length != 2) throw new IllegalArgumentException("Expected two client directories");
		for (String name : STAGES) {
			BufferedImage a = ImageIO.read(Path.of(args[0], name + ".png").toFile());
			BufferedImage b = ImageIO.read(Path.of(args[1], name + ".png").toFile());
			if (a.getWidth() != 854 || a.getHeight() != 480 || b.getWidth() != 854 || b.getHeight() != 480)
				throw new IllegalArgumentException("Expected 854x480 scene");
			System.out.print(name);
			for (int[] box : CROPS) {
				int n = 0;
				long error = 0;
				for (int y = box[1]; y < box[3]; y++) {
					for (int x = box[0]; x < box[2]; x++) {
						int left = a.getRGB(x, y);
						int right = b.getRGB(x, y);
						for (int shift = 0; shift <= 16; shift += 8) {
							error += Math.abs(((left >> shift) & 255) - ((right >> shift) & 255));
							n++;
						}
					}
				}
				double mae = error / (double) n;
				System.out.printf(java.util.Locale.ROOT, " %.2f", mae);
				if (mae > 16.0) throw new AssertionError("Visual mismatch at " + box[0] + "," + box[1]);
			}
			System.out.println();
		}
	}
}
