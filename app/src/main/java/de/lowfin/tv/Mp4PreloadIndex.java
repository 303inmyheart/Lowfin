package de.lowfin.tv;

import java.nio.ByteBuffer;

/** Locate a finite MP4's top-level moov box without scanning media payloads. */
final class Mp4PreloadIndex {
    static final long MAX_BYTES=8L*1024*1024,HEADER_RESERVE=1024;
    interface Reader {byte[] read(long position,int length) throws Exception;}
    static final class Range {final long offset,length;Range(long offset,long length){this.offset=offset;this.length=length;}}
    static long dataBudget(long budget){return budget-Math.min(MAX_BYTES+HEADER_RESERVE,Math.max(0,Math.min(budget/2,budget-EpisodePreloadPolicy.MB)));}
    static Range locate(long fileSize,Reader reader) throws Exception {
        if(fileSize<16)return null;
        long offset=0;
        for(int boxes=0;boxes<12&&fileSize-offset>=8;boxes++) {
            int headerLength=(int)Math.min(16,fileSize-offset);byte[] header=reader.read(offset,headerLength);
            if(header.length!=headerLength)return null;
            ByteBuffer data=ByteBuffer.wrap(header);long length=Integer.toUnsignedLong(data.getInt());int type=data.getInt();int minimum=8;
            if(length==1){if(headerLength<16)return null;length=data.getLong();minimum=16;}
            else if(length==0)length=fileSize-offset;
            if(length<minimum||length>fileSize-offset)return null;
            if(boxes==0&&(type!=0x66747970||length<16))return null; // ftyp
            if(type==0x6d6f6f76)return length<=MAX_BYTES?new Range(offset,length):null; // moov
            offset+=length;
        }
        return null;
    }
}
