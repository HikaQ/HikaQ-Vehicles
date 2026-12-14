import com.example.j35a.visual.EncodedVertexIndex;
import java.nio.*;
import java.util.*;

public final class EncodedVertexIndexChecks {
    private static int checks;
    public static void main(String[] args) {
        var random=new Random(80);
        for(int stride:new int[]{1,7,28,36,54,56})for(var order:new ByteOrder[]{ByteOrder.BIG_ENDIAN,ByteOrder.LITTLE_ENDIAN}) {
            int unique=317,count=unique*8,offset=13;
            var bytes=ByteBuffer.allocateDirect(count*stride+offset+11).order(order);byte[][] originals=new byte[unique][stride];
            // These patterns repeat, include signed zero and arbitrary extension bytes, and preserve seams.
            for(var value:originals)random.nextBytes(value);
            for(int vertex=0;vertex<count;vertex++)for(int b=0;b<stride;b++)bytes.put(offset+vertex*stride+b,originals[vertex%unique][b]);
            bytes.position(offset);bytes.limit(offset+count*stride);
            var index=new EncodedVertexIndex(bytes.asReadOnlyBuffer().order(order),stride);
            check(bytes.position()==offset&&bytes.limit()==offset+count*stride);
            check(index.indices.length==count);check(index.sources.length<=unique);
            for(int i=0;i<count;i++) {
                int source=index.sources[index.indices[i]];
                check(source<=i);
                for(int b=0;b<stride;b++)check(bytes.get(offset+i*stride+b)==bytes.get(offset+source*stride+b));
            }
            // A single changed shader attribute must keep that corner separate.
            if(stride>=28) {
                var seam=ByteBuffer.allocate(3*stride);seam.putInt(stride+stride-4,0x80000000);seam.putInt(2*stride+stride-4,0x7fc01234);
                check(new EncodedVertexIndex(seam,stride).sources.length==3);
            }
        }
        // Full-size all-unique stream forces 32-bit index values; no truncation or false merges.
        var large=ByteBuffer.allocate(70000*36).order(ByteOrder.nativeOrder());
        for(int i=0;i<70000;i++)large.putInt(i*36,i);
        var index=new EncodedVertexIndex(large,36);check(index.sources.length==70000);
        for(int i=0;i<70000;i++)check(index.indices[i]==i&&index.sources[i]==i);
        check(new EncodedVertexIndex(ByteBuffer.allocate(0),36).sources.length==0);
        boolean rejected=false;try{new EncodedVertexIndex(ByteBuffer.allocate(35),36);}catch(IllegalArgumentException e){rejected=true;}check(rejected);
        rejected=false;try{new EncodedVertexIndex(ByteBuffer.allocate(0),0);}catch(IllegalArgumentException e){rejected=true;}check(rejected);
        System.out.println("Encoded vertex index: "+checks+" checks passed; all bytes and original corner order retained");
    }
    private static void check(boolean value){checks++;if(!value)throw new AssertionError("Vertex index check "+checks);}
}
