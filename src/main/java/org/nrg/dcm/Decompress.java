/**
 * Copyright (c) 2008,2010,2011 Washington University
 */
package org.nrg.dcm;

import java.awt.image.BufferedImage;
import java.awt.image.ColorModel;
import java.awt.image.WritableRaster;
import java.io.File;
import java.io.FileInputStream;

import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.ByteArrayInputStream;
import java.io.OutputStream;

import java.io.IOException;

import javax.imageio.stream.MemoryCacheImageOutputStream;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.stream.ImageInputStream;

import org.dcm4che2.data.BasicDicomObject;
import org.dcm4che2.data.DicomElement;
import org.dcm4che2.data.DicomObject;
import org.dcm4che2.data.Tag;
import org.dcm4che2.data.UID;
import org.dcm4che2.data.VR;

import org.dcm4che2.io.DicomOutputStream;
import org.dcm4che2.io.DicomInputStream;
import org.dcm4che2.net.PDVInputStream;

import org.dcm4che2.data.TransferSyntax;
import org.dcm4che2.imageioimpl.plugins.dcm.DicomImageReaderSpi;
import org.dcm4che2.imageioimpl.plugins.dcm.DicomImageWriterSpi;
import org.dcm4che2.imageioimpl.plugins.dcm.DicomImageReader;
import org.dcm4che2.imageioimpl.plugins.dcm.DicomImageWriter;
import org.dcm4che2.imageio.plugins.dcm.DicomStreamMetaData;

import org.dcm4che2.image.ColorModelFactory;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;


/**
 * Decompresses a dicom image. Accepts the dicom image from a file
 * or a dicom network stream.
 * Currently only the following transfer syntaxes are supported:
 *    1.2.840.10008.1.2.5	
 *    1.2.840.10008.1.2.4.50	
 *    1.2.840.10008.1.2.4.57	
 *    1.2.840.10008.1.2.4.70	
 *    1.2.840.10008.1.2.4.80	
 *    1.2.840.10008.1.2.4.81	
 *    1.2.840.10008.1.2.4.90	
 *    1.2.840.10008.1.2.4.91	
 *    1.2.840.10008.1.2.4.100	
 * @author Aditya Siram <aditya.siram@gmail.com>
 * @author Kevin A. Archie <karchie@wustl.edu>
 *
 */

public class Decompress {
    public static TransferSyntax destinationSyntax = TransferSyntax.valueOf(UID.ImplicitVRLittleEndian);
    private static final Logger logger = LoggerFactory.getLogger(Decompress.class);

    /**
     * Are the underlying image i/o libraries available?
     * @return true if library support is available
     */
    public static boolean isSupported() {
        try {
            new DicomImageReaderSpi().createReaderInstance();
        	logger.debug("Library support for decompressing DICOM images is available.");
            return true;
        } catch (IOException e) {
            logger.info("Unable to load reader instance for decompressing DICOM images");
            logger.debug("", e);
            return false;
        } catch (NoClassDefFoundError e) {
            logger.info("No library support for decompressing DICOM images.");
            logger.debug("", e);
            return false;
        }
    }
    
    //--------------------------
    // Utility Functions
    //--------------------------

    public static String getTsuid (DicomObject in) {
        return in.getString(Tag.TransferSyntaxUID);
    }

    public static boolean needsDecompress (String tsuid) {
        return (!tsuid.equals(UID.ImplicitVRLittleEndian) && !tsuid.equals(UID.ExplicitVRLittleEndian) && !tsuid.equals(UID.ExplicitVRBigEndian));
    }

    //--------------------------
    // Conversion functions
    //--------------------------

    public static byte [] pdv2Bytes (PDVInputStream in, String tsuid) throws IOException {
        DicomObject ds = in.readDataset();
        return dicomObject2ByteStream(ds,tsuid).toByteArray();
    }

    public static byte [] file2Bytes (File in) throws IOException {
        final FileInputStream fis = new FileInputStream(in);
        boolean successful = false;
        try {
            final DicomInputStream dis = new DicomInputStream(fis);
            try {
                final byte [] dicom_out_bytes = dicomObject2Bytes(dicomInputStream2DicomObject(dis));
                successful = true;
                return dicom_out_bytes;
            }
            finally {
                try {dis.close();} catch (IOException e) {
                    if (successful) throw e;
                    else logger.error("Unable to convert dicom file to bytes " ,e);
                }
            }
        }
        finally {
            try {fis.close();} catch (IOException e) {
                logger.error("Unable to convert dicom file to bytes " ,e);
            }
        }
    }


    /**
     * Reads the dicom object from the input stream. The stream mark is advanced.
     * @param in
     * @return
     * @throws IOException
     */
    public static DicomObject dicomInputStream2DicomObject (DicomInputStream in) throws IOException {
        final DicomObject tmp = in.readDicomObject();
        final DicomObject d = new BasicDicomObject();
        tmp.copyTo(d);
        in.close();
        return d;
    }
    
    /**
     * Reads a set of bytes back in to a DicomObject
     * @param in
     * @return
     * @throws IOException
     */
    public static DicomObject bytes2DicomObject (byte [] in) throws IOException {
        final ByteArrayInputStream bis = new ByteArrayInputStream(in);
        final DicomInputStream dis = new DicomInputStream(bis);
        boolean successful = false;
        try {
            final DicomObject tmp = dis.readDicomObject();
            final DicomObject d = new BasicDicomObject();
            tmp.copyTo(d);
            successful = true;
            return d;
        }
        finally {
            try {dis.close();} catch (IOException e) {
                if (successful) throw e;
                else logger.error("Unable to convert the given bytes to a dicom object", e);
            }
        }
    }

    
    private static final int[] FILE_METAINFO_FIELDS = new int[] {
        Tag.ImplementationClassUID,
        Tag.ImplementationVersionName,
        Tag.SourceApplicationEntityTitle,
        Tag.PrivateInformationCreatorUID,
        Tag.PrivateInformation
    };

    /**
     * Writes the given DICOM object to an OutputStream.
     * @param os OutputStream destination
     * @param in DicomObject to be written
     * @param tsuid Transfer Syntax UID; if null, will be taken from 
     * @throws IOException
     */
    public static void writeDicomObjectTo(final OutputStream os, final DicomObject in, final String tsuid)
    throws IOException {
        final DicomOutputStream dos = new DicomOutputStream(os);
        boolean successful = false;
        try {
            // if no TS UID was specified, use the DICOM default (Implicit VR LE) as a default.
            final String ts = in.getString(Tag.TransferSyntaxUID, null == tsuid ? UID.ImplicitVRLittleEndian : tsuid);
            if (null != tsuid && !tsuid.equals(ts)) {
                throw new IllegalArgumentException("specifed transfer syntax UID " + tsuid
                        + " different from object transfer syntax " + ts);
            }
            final DicomObject fmi = new BasicDicomObject();
            fmi.initFileMetaInformation(in.getString(Tag.SOPClassUID),
                    in.getString(Tag.SOPInstanceStatus),
                    ts);
            for (int i = 0; i < FILE_METAINFO_FIELDS.length; i++) {
                final int tag = FILE_METAINFO_FIELDS[i];
                final DicomElement e = in.get(tag);
                if (null != e) {
                    fmi.add(e);
                }
            }
            dos.writeFileMetaInformation(fmi);
            dos.writeDataset(in.dataset(), ts);
            successful = true;
        }
        finally {
            try {
                dos.close();
            } catch (IOException e){
                if (successful) {
                    throw e;
                } else {
                    logger.error("Unable to write DICOM object to stream" ,e);
                }
            }
        }
    }

    /**
     * Converts a DicomObject to bytes. NOTE: Before converting it added the given
     * transfer syntax to the dicom object.
     *
     * @param in     The DicomObject to be converted
     * @param tsuid
     * @return
     * @throws IOException
     */
    private static ByteArrayOutputStream dicomObject2ByteStream (DicomObject in, String tsuid) throws IOException {
        final ByteArrayOutputStream bos = new ByteArrayOutputStream();
        writeDicomObjectTo(bos, in, tsuid);
        return bos;
    }

    /**
     * Converts a DicomObject into an array of bytes
     * @param in
     * @return
     * @throws IOException
     */
    public static byte[] dicomObject2Bytes(final DicomObject in, final String tsuid)
    throws IOException {
        return dicomObject2ByteStream(in, tsuid).toByteArray();
    }

    /**
     * Converts a DicomObject into an array of bytes
     * @param in
     * @return
     * @throws IOException
     */
    public static byte[] dicomObject2Bytes(final DicomObject in) throws IOException {
        return dicomObject2ByteStream(in, null).toByteArray();
    }

    /**
     * Writes a dicom object to a file
     * @param in
     * @param dst
     * @return
     * @throws IOException
     */
    public static File dicomObject2File(DicomObject in, File dst) throws IOException {
        final FileOutputStream fos = new FileOutputStream(dst);
        boolean successful = false;
        try {
            writeDicomObjectTo(fos, in, null);
            successful = true;
            return dst;
        } finally {
            try {
                fos.close();
            } catch (IOException e) {
                if (successful) {
                    throw e;
                } else {
                    logger.error("close failed", e);
                }
            }
        }
    }



    //---------------------------------------------------------
    // Decompress function stack.
    // All dicom input is converted to a byte stream which is then
    // decompressed and returned as a DicomObject
    //---------------------------------------------------------

    public static DicomObject decompress_image (File src) throws IOException {
        return decompress_image(file2Bytes(src));
    }

    public static DicomObject decompress_image (PDVInputStream in, String tsuid) throws IOException {
        return decompress_image(new ByteArrayInputStream(pdv2Bytes(in,tsuid)), tsuid);
    }

    public static DicomObject decompress_image (byte [] in) throws IOException {
        String tsuid = getTsuid(bytes2DicomObject(in));
        return decompress_image(in, tsuid);
    }

    public static DicomObject decompress_image (byte [] in, String tsuid) throws IOException {
        return decompress_image(new ByteArrayInputStream(in), tsuid);
    }

    public static DicomObject decompress_image (ByteArrayInputStream in, String tsuid) throws IOException {
        // create a reader and set the input to the input stream just created.
        final DicomImageReader reader = (DicomImageReader) new DicomImageReaderSpi().createReaderInstance();
        boolean successful = false;
        try {
            final ImageInputStream reader_in = ImageIO.createImageInputStream(in);
            try {
                reader.setInput(reader_in, true);
                // pipe the output into a byte array through a DicomOutputStream
                final ByteArrayOutputStream baos = new ByteArrayOutputStream();
                final DicomOutputStream dos = new DicomOutputStream(baos);
                try {
                    final MemoryCacheImageOutputStream mos = new MemoryCacheImageOutputStream(dos);
                    try {
                        // hook the output stream into the image writer
                        final DicomImageWriter writer = (DicomImageWriter) new DicomImageWriterSpi().createWriterInstance();
                        writer.setOutput(mos);

                        // copy the metadata from the incoming dicom object replacing the transfer
                        // syntax with the desired outgoing transfer syntax
                        final DicomStreamMetaData in_meta = (DicomStreamMetaData) reader.getStreamMetadata();
                        final DicomObject ds = in_meta.getDicomObject();
                        final DicomStreamMetaData writeMeta = new DicomStreamMetaData();
                        final DicomObject newDs = new BasicDicomObject();
                        ds.copyTo(newDs);
                        newDs.putString(Tag.TransferSyntaxUID, VR.UI, destinationSyntax.uid());
                        writeMeta.setDicomObject(newDs);
                        writer.prepareWriteSequence(writeMeta);

                        // read and interpret the incoming image
                        int frames = ds.getInt(Tag.NumberOfFrames, 1);
                        for (int i = 0; i < frames ; i++) {
                            final WritableRaster r = (WritableRaster) reader.readRaster(i, null);
                            final ColorModel cm = ColorModelFactory.createColorModel(ds);
                            final BufferedImage bi = new BufferedImage(cm,r,false,null);
                            final IIOImage iio = new IIOImage(bi,null,null);
                            writer.writeToSequence(iio,null);   
                        }

                        // close off the image with a Delimitation item.
                        writer.endWriteSequence();

                        //return a new dicom object created using the bytes in the output stream
                        final byte [] dicom_out_bytes = baos.toByteArray();
                        final DicomObject dicom_out = bytes2DicomObject(dicom_out_bytes);

                        successful = true;
                        return dicom_out;
                    }
                    finally {
                        try {mos.close();} catch (IOException e) {
                            if (successful) throw e;
                            else logger.error ("Unable to decompress this dicom file " ,e);
                        }
                    }
                }
                finally {
                    try {dos.close();} catch (IOException e) {
                        logger.error ("Unable to decompress this dicom file " ,e);
                    }
                }
            }
            finally {
                try {reader_in.close();} catch (IOException e) {
                    logger.error ("Unable to decompress this dicom file " ,e);
                }
            }
        }
        finally {
            try {reader.dispose();} catch (Throwable e) {
                logger.error("Unable to decompress this dicom file " ,e);
            }
        }
    }
}