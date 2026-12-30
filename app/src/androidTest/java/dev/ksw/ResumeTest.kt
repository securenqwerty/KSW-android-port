package dev.ksw

import android.graphics.PixelFormat
import android.media.ImageReader
import kotlin.math.abs

// Exercise the production JNI path, including eglSwapBuffers. Each RGB
// component observes a different piece of retained state.
fun checkResume() {
    val src = Array(6) { "" }
    src[0] =
        """
        // @substeps 1
        void mainImage(out vec4 c,in vec2 xy) {
           c=vec4(texture(iChannel0,xy/iResolution.xy).r + 0.125,0.,0.,1.);
        }
    """
            .trimIndent()
    src[4] =
        """
        void mainImage(out vec4 c,in vec2 xy) {
           c=vec4(texture(iChannel0,xy/iResolution.xy).r,float(iFrame)/8.,iTime,1.);
        }
    """
    val routes =
        IntArray(20) { -1 }
            .apply {
                this[0] = 10
                this[16] = 10
            }
    val input =
        FloatArray(26).apply {
            this[0] = .125f
            this[1] = 8f
        }
    fun sink(n: Int = 64) = ImageReader.newInstance(n, n, PixelFormat.RGBA_8888, 3)
    repeat(2) {
        sink().use { first ->
            val session =
                Native.start(first.surface, src, routes, arrayOfNulls(4), 1f, 0, false, false)
            fun verify(reader: ImageReader, frame: Int) {
                check(Native.frame(session, input, ByteArray(1024)))
                for (i in 1..100) {
                    val image = reader.acquireLatestImage()
                    if (image != null) {
                        image.use {
                            val data = image.planes[0].buffer
                            for (j in 0..2) {
                                val value = data.get(j).toInt() and 255
                                val expected = 32 * (if (j == 1) frame else frame + 1)
                                check(abs(value - expected) <= 2) {
                                    "Frame $frame, channel $j expected $expected got $value"
                                }
                            }
                        }
                        return
                    }
                    Thread.sleep(10)
                }
                error("No frame")
            }
            try {
                verify(first, 0)
                verify(first, 1)
                Native.detach(session)
                sink().use { second ->
                    check(Native.attach(session, second.surface))
                    verify(second, 2)
                    verify(second, 3)
                    Native.detach(session)
                }
                sink(128).use { larger -> check(!Native.attach(session, larger.surface)) }
            } finally {
                Native.stop(session)
            }
        }
    }
}
