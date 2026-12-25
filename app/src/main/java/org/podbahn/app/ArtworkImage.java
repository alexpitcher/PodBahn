package org.podbahn.app;

import java.io.IOException;

/**
 * Decoded track artwork, free of Android types.
 *
 * Pixel format codes and byte order follow the artwork tables in Rockbox's
 * apps/iap/iap-lingo4.c: 0x02 is RGB 565 little-endian and 0x03 RGB 565 big-endian,
 * with red in bits 15-11. Monochrome 0x01 is not decoded. No iPod has confirmed this.
 */
final class ArtworkImage {
    static final int RGB565_LE=2, RGB565_BE=3;

    final int width, height;
    /** The corners as sent. The reference does not say whether the second is inclusive, so nothing is cropped. */
    final int insetLeft, insetTop, insetRight, insetBottom;
    /** Row-major ARGB, without the row padding. */
    final int[] argb;

    private ArtworkImage(int width,int height,int left,int top,int right,int bottom,int[] argb) {
        this.width=width; this.height=height;
        insetLeft=left; insetTop=top; insetRight=right; insetBottom=bottom;
        this.argb=argb;
    }
    int bytes() { return argb.length*4; }

    static ArtworkImage decode(CarLibrary.Artwork art) throws IOException {
        if (art.pixels==null || art.used!=art.pixels.length) throw new IOException("artwork incomplete");
        if (art.format!=RGB565_LE && art.format!=RGB565_BE) throw new IOException("unsupported artwork format "+art.format);
        if (art.width<1 || art.height<1 || art.stride<art.width*2 ||
                (long)art.stride*art.height!=art.pixels.length) throw new IOException("artwork size");
        if (art.insetLeft>art.insetRight || art.insetRight>art.width ||
                art.insetTop>art.insetBottom || art.insetBottom>art.height) throw new IOException("artwork inset");
        int[] out=new int[art.width*art.height];
        int high=art.format==RGB565_BE ? 0 : 1;
        for (int y=0;y<art.height;y++) for (int x=0;x<art.width;x++) {
            int at=y*art.stride+x*2;
            int v=Iap.u(art.pixels[at+high])<<8 | Iap.u(art.pixels[at+1-high]);
            int r=v>>>11, g=v>>>5&63, b=v&31;
            out[y*art.width+x]=0xff000000 | (r<<3|r>>>2)<<16 | (g<<2|g>>>4)<<8 | (b<<3|b>>>2);
        }
        return new ArtworkImage(art.width,art.height,art.insetLeft,art.insetTop,art.insetRight,art.insetBottom,out);
    }
}
