package org.fogofwarlabs.sc4j.screnhanced.script.sync;

import org.fogofwarlabs.sc4j.base.exception.Exceptions;
import org.fogofwarlabs.sc4j.engine.script.ScriptCall;
import org.fogofwarlabs.sc4j.engine.script.ScriptNull;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.io.ByteArrayOutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Encodes the values that the scripts submit as script commands and decodes them back into values.
 * <p>
 * A value is {@link ScriptNull#INSTANCE} (or {@code null} as a whole value), a {@link Boolean}, a {@link Number}, a {@link String}, a {@link List} of
 * values or a {@link Map} of {@link String} keys to values in the map's order, as {@link ScriptCall#getPlainValue} reads a script value. Each value
 * starts with a tag byte: {@code 0} null, {@code 1} false, {@code 2} true, {@code 3} an integer of the signed 32-bit range as four little-endian
 * bytes, {@code 4} any other number as eight little-endian bytes of its IEEE 754 double, {@code 5} a string as its UTF-8 length and bytes, {@code 6}
 * an array as its length and elements, {@code 7} an object as its property count and pairs of a key (as a string without its tag) and a value.
 * Lengths and counts are unsigned LEB128 numbers. Values nest at most {@value #MAXIMUM_DEPTH} levels.
 */
public final class ScriptValueUtils {
    /**
     * The deepest nesting of arrays and objects in a value.
     */
    public static final int MAXIMUM_DEPTH = 64;

    private static final int NULL_TAG = 0;
    private static final int FALSE_TAG = 1;
    private static final int TRUE_TAG = 2;
    private static final int INTEGER_TAG = 3;
    private static final int DOUBLE_TAG = 4;
    private static final int STRING_TAG = 5;
    private static final int ARRAY_TAG = 6;
    private static final int OBJECT_TAG = 7;

    private static final int BYTE_MASK = 0xFF;
    private static final int VARIABLE_LENGTH_BITS = 7;
    private static final int VARIABLE_LENGTH_MASK = 0x7F;
    private static final int VARIABLE_LENGTH_MORE = 0x80;
    /**
     * The bits a variable-length number holds at most: those of a non-negative {@code int}.
     */
    private static final int VARIABLE_LENGTH_LIMIT = Integer.SIZE - 1;

    /**
     * Reads the bytes of an encoded value.
     */
    private static final class Reader {
        private final byte @NotNull [] data;

        private int position;

        private Reader(byte @NotNull [] data) {
            this.data = data;

            this.position = 0;
        }

        private int readByte() {
            if (this.position >= this.data.length) {
                throw Exceptions.newIllegalArgumentException("The value ends at byte {0} before its end.", this.position);
            }

            return this.data[this.position++] & BYTE_MASK;
        }

        private long readLittleEndian(int byteCount) {
            long value = 0;

            for (int index = 0; index < byteCount; index++) {
                value |= (long) this.readByte() << index * Byte.SIZE;
            }

            return value;
        }

        /**
         * Reads a length or count, at most the number of bytes left.
         */
        private int readLength() {
            int value = 0;

            for (int shift = 0; shift < VARIABLE_LENGTH_LIMIT; shift += VARIABLE_LENGTH_BITS) {
                int next = this.readByte();

                value |= (next & VARIABLE_LENGTH_MASK) << shift;

                if ((next & VARIABLE_LENGTH_MORE) == 0) {
                    if (value < 0 || value > this.data.length - this.position) {
                        throw Exceptions.newIllegalArgumentException("The length {0} at byte {1} exceeds the value.", value, this.position);
                    }

                    return value;
                }
            }

            throw Exceptions.newIllegalArgumentException("The length at byte {0} is too long.", this.position);
        }

        private @NotNull String readString() {
            int length = this.readLength();
            String text = new String(this.data, this.position, length, StandardCharsets.UTF_8);

            this.position += length;

            return text;
        }
    }


    /**
     * Encodes a value. The value and the values inside it must be of the encoded kinds and nested at most {@value #MAXIMUM_DEPTH} levels.
     *
     * @param value the value
     * @return the encoded bytes
     * @throws IllegalArgumentException if the value or a value inside it is of another kind, or the value nests deeper
     */
    public static byte @NotNull [] encode(@Nullable Object value) {
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        writeValue(output, value, 0);

        return output.toByteArray();
    }

    private static void writeValue(@NotNull ByteArrayOutputStream output, @Nullable Object value, int depth) {
        if ((value instanceof List<?> || value instanceof Map<?, ?>) && depth >= MAXIMUM_DEPTH) {
            throw Exceptions.newIllegalArgumentException("The value nests deeper than {0} levels.", MAXIMUM_DEPTH);
        }

        switch (value) {
            case null -> output.write(NULL_TAG);
            case ScriptNull ignored -> output.write(NULL_TAG);
            case Boolean bool -> output.write(bool ? TRUE_TAG : FALSE_TAG);
            case Number number when !(number instanceof BigInteger) -> writeNumber(output, number.doubleValue());
            case String text -> {
                output.write(STRING_TAG);
                writeString(output, text);
            }
            case List<?> elements -> {
                output.write(ARRAY_TAG);
                writeLength(output, elements.size());

                for (Object element : elements) {
                    writeValue(output, element, depth + 1);
                }
            }
            case Map<?, ?> entries -> {
                output.write(OBJECT_TAG);
                writeLength(output, entries.size());

                for (Map.Entry<?, ?> entry : entries.entrySet()) {
                    if (!(entry.getKey() instanceof String key)) {
                        throw Exceptions.newIllegalArgumentException("The key {0} is no string.", entry.getKey());
                    }

                    writeString(output, key);
                    writeValue(output, entry.getValue(), depth + 1);
                }
            }
            default -> throw Exceptions.newIllegalArgumentException("A value of {0} cannot be encoded.", value.getClass().getName());
        }
    }

    private static void writeNumber(@NotNull ByteArrayOutputStream output, double number) {
        int integer = (int) number;

        if (integer == number && (integer != 0 || Double.doubleToRawLongBits(number) == 0L)) {
            output.write(INTEGER_TAG);
            writeLittleEndian(output, integer, Integer.BYTES);
        } else {
            output.write(DOUBLE_TAG);
            writeLittleEndian(output, Double.doubleToRawLongBits(number), Double.BYTES);
        }
    }

    private static void writeString(@NotNull ByteArrayOutputStream output, @NotNull String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);

        writeLength(output, bytes.length);
        output.writeBytes(bytes);
    }

    private static void writeLength(@NotNull ByteArrayOutputStream output, int length) {
        int rest = length;

        while (rest > VARIABLE_LENGTH_MASK) {
            output.write(rest & VARIABLE_LENGTH_MASK | VARIABLE_LENGTH_MORE);
            rest >>>= VARIABLE_LENGTH_BITS;
        }

        output.write(rest);
    }

    private static void writeLittleEndian(@NotNull ByteArrayOutputStream output, long value, int byteCount) {
        for (int index = 0; index < byteCount; index++) {
            output.write((int) (value >>> index * Byte.SIZE) & BYTE_MASK);
        }
    }


    /**
     * Decodes an encoded value into new values.
     *
     * @param data the encoded bytes
     * @return the value: {@link ScriptNull#INSTANCE}, a {@link Boolean}, an {@link Integer} or {@link Double}, a {@link String}, a new {@link ArrayList} or a new {@link LinkedHashMap}
     * @throws IllegalArgumentException if the bytes are not one well-formed value
     */
    public static @NotNull Object decode(byte @NotNull [] data) {
        Reader reader = new Reader(data);
        Object value = readValue(reader, 0);

        if (reader.position != data.length) {
            throw Exceptions.newIllegalArgumentException("The value ends at byte {0} of {1}.", reader.position, data.length);
        }

        return value;
    }

    private static @NotNull Object readValue(@NotNull Reader reader, int depth) {
        int tag = reader.readByte();

        if ((tag == ARRAY_TAG || tag == OBJECT_TAG) && depth >= MAXIMUM_DEPTH) {
            throw Exceptions.newIllegalArgumentException("The value nests deeper than {0} levels.", MAXIMUM_DEPTH);
        }

        return switch (tag) {
            case NULL_TAG -> ScriptNull.INSTANCE;
            case FALSE_TAG -> Boolean.FALSE;
            case TRUE_TAG -> Boolean.TRUE;
            case INTEGER_TAG -> (int) reader.readLittleEndian(Integer.BYTES);
            case DOUBLE_TAG -> Double.longBitsToDouble(reader.readLittleEndian(Double.BYTES));
            case STRING_TAG -> reader.readString();
            case ARRAY_TAG -> {
                int length = reader.readLength();
                List<Object> elements = new ArrayList<>(length);

                for (int index = 0; index < length; index++) {
                    elements.add(readValue(reader, depth + 1));
                }

                yield elements;
            }
            case OBJECT_TAG -> {
                int count = reader.readLength();
                Map<String, Object> entries = new LinkedHashMap<>();

                for (int index = 0; index < count; index++) {
                    String key = reader.readString();

                    entries.put(key, readValue(reader, depth + 1));
                }

                yield entries;
            }
            default -> throw Exceptions.newIllegalArgumentException("The tag {0} at byte {1} is no value.", tag, reader.position - 1);
        };
    }


    private ScriptValueUtils() {
    }
}
