package com.damn.anotherglass.shared.rpc;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.damn.anotherglass.shared.translate.TranslateFrameData;
import com.damn.anotherglass.shared.voice.VoiceCommandData;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Random;

public class AttachmentTest {

    /** Any bytes, also new lines. Longer than the buffers. */
    private static byte[] picture() {
        byte[] picture = new byte[50_000];
        new Random(1).nextBytes(picture);
        return picture;
    }

    private static byte[] write(RPCMessage... messages) throws Exception {
        ByteArrayOutputStream stream = new ByteArrayOutputStream();
        JsonMessageSerializer serializer =
                new JsonMessageSerializer(new ByteArrayInputStream(new byte[0]), stream);
        for (RPCMessage message : messages) serializer.writeMessage(message);
        return stream.toByteArray();
    }

    private static JsonMessageSerializer reader(InputStream stream) {
        return new JsonMessageSerializer(stream, new ByteArrayOutputStream());
    }

    /** Arrives in small pieces, as over Bluetooth. */
    private static InputStream slow(byte[] data, int piece) {
        return new ByteArrayInputStream(data) {
            @Override
            public synchronized int read(byte[] target, int offset, int length) {
                return super.read(target, offset, Math.min(length, piece));
            }
        };
    }

    @Test
    public void isBetweenOtherMessages() throws Exception {
        byte[] data = write(
                new RPCMessage("a", new VoiceCommandData("caf\u00e9 \u51fa\u53e3")),
                new RPCMessage("b", new TranslateFrameData(7, picture(), true)),
                new RPCMessage("c", new VoiceCommandData("second")));
        assertTrue("not as text", data.length < 50_500);
        for (int piece : new int[]{1, 7, 990, 1 << 20}) {
            JsonMessageSerializer reader = reader(slow(data, piece));
            assertEquals("caf\u00e9 \u51fa\u53e3", ((VoiceCommandData) reader.readMessage().payload).phrase);
            TranslateFrameData frame = (TranslateFrameData) reader.readMessage().payload;
            assertEquals(7, frame.id);
            assertTrue(frame.still);
            assertArrayEquals(picture(), frame.image);
            assertEquals("second", ((VoiceCommandData) reader.readMessage().payload).phrase);
            assertFalse(reader.isReady());
            assertNull(reader.readMessage());
        }
    }

    @Test
    public void canBeMissing() throws Exception {
        TranslateFrameData frame = (TranslateFrameData) reader(new ByteArrayInputStream(
                write(new RPCMessage("b", new TranslateFrameData(1, null, false))))).readMessage().payload;
        assertEquals(1, frame.id);
        assertNull(frame.image);
    }

    @Test
    public void isSkippedWithAnUnknownMessage() throws Exception {
        String text = "{\"service\":\"x\",\"type\":\"com.example.New\",\"payload\":{},\"attachment\":3}\n{\n}"
                + "{\"service\":\"next\"}\n";
        JsonMessageSerializer reader =
                reader(new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8)));
        assertNull(reader.readMessage().payload);
        assertEquals("next", reader.readMessage().service);
    }

    @Test(expected = EOFException.class)
    public void connectionIsLostInTheMiddle() throws Exception {
        byte[] data = write(new RPCMessage("b", new TranslateFrameData(1, picture(), false)));
        reader(new ByteArrayInputStream(data, 0, 30_000)).readMessage();
    }
}
