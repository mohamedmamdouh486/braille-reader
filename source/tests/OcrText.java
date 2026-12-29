import com.mohamed.braille.BrailleOcr;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;

/** Prints the Arabic text the app would produce for one image. */
public class OcrText {
    public static void main(String[] args) throws Exception {
        BrailleOcr ocr = new BrailleOcr(args[1], args[2], 2);
        BufferedImage img = ImageIO.read(new File(args[0]));
        int w = img.getWidth(), h = img.getHeight();
        int[] px = img.getRGB(0, 0, w, h, null, 0, w);
        long t0 = System.currentTimeMillis();
        BrailleOcr.Result r = ocr.recognize(px, w, h);
        System.out.println("cells=" + r.cellCount + " ms=" + (System.currentTimeMillis() - t0));
        for (String line : r.lines) System.out.println("LINE: " + line);
        ocr.close();
    }
}
