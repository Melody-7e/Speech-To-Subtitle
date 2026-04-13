package com.ri;

import java.io.*;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.UnsupportedAudioFileException;

import io.github.givimad.whisperjni.WhisperContext;
import io.github.givimad.whisperjni.WhisperFullParams;
import io.github.givimad.whisperjni.WhisperJNI;
import ws.schild.jave.Encoder;
import ws.schild.jave.EncoderException;
import ws.schild.jave.MultimediaObject;
import ws.schild.jave.encode.AudioAttributes;
import ws.schild.jave.encode.EncodingAttributes;

public class Utils {
    public static void convertSpeechToSubtitle(File in, File out)
            throws IOException, EncoderException
    {
        try {
            WhisperJNI.loadLibrary();
        } catch (Exception e) {
            System.load(getAbsoluteFile("lib/whisper-jni_full.dll").toString());
        }

        WhisperJNI     whisper = new WhisperJNI();
        WhisperContext ctx     = whisper.init(getAbsoluteFile("ggml-base.bin"));

        try {
            WhisperFullParams params = new WhisperFullParams();
            params.language      = "auto";
            params.printProgress = true;

            float[] samples;
            try {
                samples = Utils.getSamples(in);
            } catch (IOException e) {
                throw new IOException("IO error while reading Audio file: " + in.getAbsolutePath(), e);
            }

            int result = whisper.full(ctx, params, samples, samples.length);

            if (result != 0) {
                throw new RuntimeException("Audio Transcription failed: Error code: " + result);
            }

            try (BufferedWriter writer = new BufferedWriter(
                    new OutputStreamWriter(new FileOutputStream(out), StandardCharsets.UTF_8))) {

                int nSegments = whisper.fullNSegments(ctx);

                int counter = 0;
                for (int i = 0; i < nSegments; i++) {
                    long   t0   = whisper.fullGetSegmentTimestamp0(ctx, i);
                    long   t1   = whisper.fullGetSegmentTimestamp1(ctx, i);
                    String text = whisper.fullGetSegmentText(ctx, i);

                    text = text.replaceAll("[\\[(].*?[)\\]]|♪", "").trim();

                    if (text.isEmpty()) {
                        continue;
                    }

                    counter++;

                    double startSec = t0/100.0;
                    double endSec   = t1/100.0;

                    writer.write(counter + "\n");
                    writer.write(formatSrtTime(startSec, endSec) + "\n");
                    writer.write(text + "\n\n");
                }
            }
        } finally {
            whisper.free(ctx);
        }
    }


    public static Path getAbsoluteFile(String pathInJar)
            throws IOException
    {
        String[] parts    = pathInJar.split("/");
        String   filename = parts[parts.length - 1];

        Path tempPath = Files.createTempFile("sts_", "_" + filename);
        tempPath.toFile().deleteOnExit();

        try (InputStream is = Utils.class.getClassLoader().getResourceAsStream(pathInJar)) {
            if (is == null) {
                throw new FileNotFoundException("Library " + pathInJar + " not found in JAR");
            }
            Files.copy(is, tempPath, StandardCopyOption.REPLACE_EXISTING);
        }

        return tempPath.toAbsolutePath();
    }


    private static float[] getSamples(File sourceFile)
            throws EncoderException, IOException
    {
        File tempWav = File.createTempFile("whisper_input", ".wav");
        tempWav.deleteOnExit();

        // 1. Set Audio Attributes for Whisper (16kHz, Mono, PCM)
        AudioAttributes audio = new AudioAttributes();
        audio.setCodec("pcm_s16le"); // 16-bit PCM
        audio.setSamplingRate(16000);
        audio.setChannels(1);

        EncodingAttributes attrs = new EncodingAttributes();
        attrs.setOutputFormat("wav");
        attrs.setAudioAttributes(audio);

        // 2. Encode to temporary WAV
        Encoder encoder = new Encoder();
        encoder.encode(new MultimediaObject(sourceFile), tempWav, attrs);

        // 3. Use our previous method to get the float[]
        return readWavToFloatArray(tempWav);
    }

    private static float[] readWavToFloatArray(File wavFile)
            throws IOException
    {
        try (AudioInputStream ais = AudioSystem.getAudioInputStream(wavFile)) {
            AudioFormat format = ais.getFormat();

            // Whisper require 16kHz Mono
            if (format.getSampleRate() != 16000f) {
                throw new IllegalArgumentException("Unsupported sample rate: " + format.getSampleRate() + "Hz. Please use 16000Hz.");
            }
            if (format.getChannels() != 1) {
                throw new IllegalArgumentException("Audio must be Mono (1 channel).");
            }

            byte[]  audioBytes   = ais.readAllBytes();
            int     numSamples   = audioBytes.length/2; // 2 bytes per 16-bit sample
            float[] floatSamples = new float[numSamples];

            // Wrap bytes to handle Little Endian conversion easily
            ByteBuffer buffer = ByteBuffer.wrap(audioBytes);
            buffer.order(ByteOrder.LITTLE_ENDIAN);

            for (int i = 0; i < numSamples; i++) {
                // Read 16-bit short and normalize to range [-1.0, 1.0]
                short shortSample = buffer.getShort();
                floatSamples[i] = shortSample/32768.0f;
            }

            return floatSamples;
        } catch (UnsupportedAudioFileException e) {
            throw new RuntimeException(e);
        }
    }

    private static String formatSrtTime(double start, double end) {
        int h1  = (int) (start/3600);
        int m1  = (int) ((start%3600)/60);
        int s1  = (int) (start%60);
        int ms1 = (int) ((start - (int) start)*1000);

        int h2  = (int) (end/3600);
        int m2  = (int) ((end%3600)/60);
        int s2  = (int) (end%60);
        int ms2 = (int) ((end - (int) end)*1000);

        return String.format("%02d:%02d:%02d,%03d --> %02d:%02d:%02d,%03d", h1, m1, s1, ms1, h2, m2, s2, ms2);
    }
}
