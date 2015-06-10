package org.nrg.dcm;

import org.dcm4che2.io.DicomInputStream;
import org.dcm4che2.util.CloseUtils;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Iterator;

@SuppressWarnings("unused")
public class Dcm2Jpg {
	
	private static final int frame = 1;
	private static boolean rescannedForPlugins = false;
	
	public static boolean canConvert () {
		Iterator<ImageReader> iterator = ImageIO.getImageReadersByFormatName("DICOM");
		return iterator.hasNext();
	}
	
	public static boolean isDicom (File f) {
		DicomInputStream dis = null;
		try {
			dis = new DicomInputStream(new FileInputStream(f));
			dis.readFileMetaInformation();
			return true;
		}
		catch (IOException e) {
			return false;
		}
		finally {
			CloseUtils.safeClose(dis);
		}
	}
	
	public static byte[] convert (File in) throws IOException {
		if (!Dcm2Jpg.rescannedForPlugins) {
			ImageIO.scanForPlugins();
			Dcm2Jpg.rescannedForPlugins = true;
		}
		Iterator<ImageReader> iterator = ImageIO.getImageReadersByFormatName("DICOM");
		if (iterator.hasNext()) {
			try (ImageInputStream iis = ImageIO.createImageInputStream(in)) {
				ImageReader reader = iterator.next();
				ImageReadParam param = reader.getDefaultReadParam();
				reader.setInput(iis, false);
				BufferedImage image = reader.read(frame - 1, param);
				if (image == null) {
					throw new IOException("Could not read from input stream");
				}
				ByteArrayOutputStream output = new ByteArrayOutputStream();
				ImageIO.write(image, "jpg", output);
				return output.toByteArray();
			}
		} else {
			throw new IOException("Could not find a JPEG converter");
		}
	}
}
