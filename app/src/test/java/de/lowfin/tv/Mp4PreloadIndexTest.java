package de.lowfin.tv;

import java.nio.ByteBuffer;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class Mp4PreloadIndexTest {
    private byte[] header(long length,int type){return ByteBuffer.allocate(16).putInt((int)length).putInt(type).array();}
    @Test public void metadataAtTheEndOfALargeFileIsLocatedByHeadersOnly() throws Exception {
        long media=3_000_000_000L,offset=16+media;List<Long> reads=new ArrayList<>();
        Mp4PreloadIndex.Range range=Mp4PreloadIndex.locate(offset+4096,(position,length)-> {
            reads.add(position);assertTrue(length<=16);
            if(position==0)return header(16,0x66747970);
            if(position==16)return ByteBuffer.allocate(16).putInt(1).putInt(0x6d646174).putLong(media).array();
            assertEquals(offset,position);return header(4096,0x6d6f6f76);
        });
        assertNotNull(range);assertEquals(offset,range.offset);assertEquals(4096,range.length);assertEquals(3,reads.size());
    }
    @Test public void oversizedMalformedOrMissingIndexesAreRejected() throws Exception {
        assertNull(Mp4PreloadIndex.locate(100,(p,n)->header(1000,0x66747970)));
        assertNull(Mp4PreloadIndex.locate(100,(p,n)->header(100,0x6d646174)));
        assertNull(Mp4PreloadIndex.locate(32,(p,n)->p==0?header(16,0x66747970):header(0,0x6d646174)));
        long size=Mp4PreloadIndex.MAX_BYTES+100;
        assertNull(Mp4PreloadIndex.locate(size,(p,n)->p==0?header(16,0x66747970):header(size-16,0x6d6f6f76)));
        assertNull(Mp4PreloadIndex.locate(100,(p,n)->ByteBuffer.allocate(16).putInt(1).putInt(0x66747970).putLong(Long.MIN_VALUE).array()));
    }
    @Test public void probeCountAndDataReservationRemainBounded() throws Exception {
        int[] reads={0};assertNull(Mp4PreloadIndex.locate(1024,(p,n)->{reads[0]++;return p==0?header(16,0x66747970):header(8,0x66726565);}));assertEquals(12,reads[0]);
        for(long budget:new long[]{EpisodePreloadPolicy.MB,2*EpisodePreloadPolicy.MB,8*EpisodePreloadPolicy.MB,32*EpisodePreloadPolicy.MB}) {
            long data=Mp4PreloadIndex.dataBudget(budget);assertTrue(data>=EpisodePreloadPolicy.MB);assertTrue(data<=budget);assertTrue(budget-data<=Mp4PreloadIndex.MAX_BYTES+Mp4PreloadIndex.HEADER_RESERVE);
        }
    }
}
