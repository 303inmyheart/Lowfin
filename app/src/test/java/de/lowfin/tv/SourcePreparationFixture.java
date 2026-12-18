package de.lowfin.tv;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** Enlarge legal padding in synthetic media without changing sample offsets or timing. */
final class SourcePreparationFixture {
    static byte[] largeLateIndex() throws Exception {
        byte[] original;try(InputStream input=SourcePreparationFixture.class.getResourceAsStream("/source-preparation/late-opus.mp4")){if(input==null)throw new IOException("Fixture missing");original=input.readAllBytes();}
        ByteArrayOutputStream result=new ByteArrayOutputStream();
        for(int position=0;position<original.length;) {
            int length=ByteBuffer.wrap(original,position,4).getInt(),type=ByteBuffer.wrap(original,position+4,4).getInt();
            if(length<8||length>original.length-position)throw new IOException("Invalid fixture box");
            byte[] payload=Arrays.copyOfRange(original,position+8,position+length);
            int padding=type==0x6d646174?10*1024*1024:type==0x6d6f6f76?3*1024*1024+8:0;
            result.write(ByteBuffer.allocate(8).putInt(length+padding).putInt(type).array());
            if(type==0x6d6f6f76){result.write(ByteBuffer.allocate(8).putInt(padding).putInt(0x66726565).array());result.write(new byte[padding-8]);}
            result.write(payload);if(type==0x6d646174)result.write(new byte[padding]);position+=length;
        }
        return result.toByteArray();
    }
}
