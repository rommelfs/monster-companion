package io.flutter.plugin.common;
/** Test-only codec, sufficient for the bridge's fixed double[2] contract. */
public final class StandardMessageCodec {
 public static Runnable beforeEncode;
 public static final StandardMessageCodec INSTANCE=new StandardMessageCodec();
 public java.nio.ByteBuffer encodeMessage(Object value){if(beforeEncode!=null)beforeEncode.run();double[] a=(double[])value;return java.nio.ByteBuffer.allocateDirect(16).putDouble(a[0]).putDouble(a[1]);}
}
