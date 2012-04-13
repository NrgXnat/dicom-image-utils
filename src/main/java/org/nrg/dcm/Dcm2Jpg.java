package org.nrg.dcm;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Iterator;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import org.dcm4che2.imageio.plugins.dcm.DicomImageReadParam;
import org.dcm4che2.imageioimpl.plugins.dcm.DicomImageReader;
import org.dcm4che2.imageioimpl.plugins.dcm.DicomImageReaderSpi;

import org.dcm4che2.io.DicomInputStream;
import org.dcm4che2.util.CloseUtils;

import com.sun.image.codec.jpeg.JPEGCodec;
import com.sun.image.codec.jpeg.JPEGImageEncoder;
import org.dcm4che2.util.CloseUtils;

import com.sun.image.codec.jpeg.JPEGCodec;
import com.sun.image.codec.jpeg.JPEGImageEncoder;


public class Dcm2Jpg {
	
	private static final int frame = 1;
	private static boolean rescannedForPlugins = false;
	
	public static boolean canConvert () {
		Iterator<ImageReader> iter = ImageIO.getImageReadersByFormatName("DICOM");
		return iter.hasNext();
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
		ByteArrayOutputStream bout = null; 
		Iterator<ImageReader> iter = ImageIO.getImageReadersByFormatName("DICOM");
		if (iter.hasNext()) {
			ImageReader reader = iter.next();
			DicomImageReaderSpi spi = new DicomImageReaderSpi();
			ImageReadParam param = reader.getDefaultReadParam();
			ImageInputStream iis = ImageIO.createImageInputStream(in);
			BufferedImage bi;  
			try {
				reader.setInput(iis, false);
				bi = reader.read(frame - 1, param);
				if (bi == null) {
					throw new IOException("Could not read from input stream");
				}
				bout = new ByteArrayOutputStream();
				JPEGImageEncoder enc = JPEGCodec.createJPEGEncoder(bout);
				enc.encode(bi);
			} finally {
				CloseUtils.safeClose(iis);
			}
			return bout.toByteArray();
		}
		else {
			throw new IOException("Could not find a JPEG converter");
		}
	}
}
