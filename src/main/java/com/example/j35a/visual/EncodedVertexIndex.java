package com.example.j35a.visual;

import java.nio.ByteBuffer;
import java.util.Arrays;

/** Lossless indexing of the actual encoded attributes, including shader-pack extensions. */
public final class EncodedVertexIndex {
    public final int[] sources,indices;
    public EncodedVertexIndex(ByteBuffer data,int stride) {
        if(stride<=0||data.remaining()%stride!=0)throw new IllegalArgumentException("Incomplete vertex stream");
        int count=data.remaining()/stride,capacity=1;
        while(capacity<Math.max(2,Math.multiplyExact(count,2)))capacity=Math.multiplyExact(capacity,2);
        int[] table=new int[capacity],unique=new int[count];Arrays.fill(table,-1);
        indices=new int[count];int size=0,base=data.position();
        for(int vertex=0;vertex<count;vertex++) {
            int p=base+vertex*stride,h=0x811c9dc5,k=0;
            for(;k+4<=stride;k+=4)h=Integer.rotateLeft(h^data.getInt(p+k),13)*0x9e3779b1;
            for(;k<stride;k++)h=(h^(data.get(p+k)&255))*0x01000193;
            h^=h>>>16;int slot=h&(capacity-1);
            while(table[slot]>=0&&!equal(data,p,base+unique[table[slot]]*stride,stride))slot=(slot+1)&(capacity-1);
            if(table[slot]<0) {table[slot]=size;unique[size++]=vertex;}
            indices[vertex]=table[slot];
        }
        sources=Arrays.copyOf(unique,size);
    }
    private static boolean equal(ByteBuffer b,int a,int c,int bytes) {
        int i=0;for(;i+8<=bytes;i+=8)if(b.getLong(a+i)!=b.getLong(c+i))return false;
        for(;i<bytes;i++)if(b.get(a+i)!=b.get(c+i))return false;
        return true;
    }
}
