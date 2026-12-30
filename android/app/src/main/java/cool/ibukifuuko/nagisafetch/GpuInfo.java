package cool.ibukifuuko.nagisafetch;

import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;

/** Run once per details session on a worker, never borrowing a UI GL context. */
final class GpuInfo {
    final String vendor, renderer, version;
    private GpuInfo(String vendor, String renderer, String version) {
        this.vendor = vendor;
        this.renderer = renderer;
        this.version = version;
    }
    private static String gl(int key) {
        String s = GLES20.glGetString(key);
        return s == null || s.trim().isEmpty() ? Live.NA : s.trim();
    }
    static GpuInfo read() {
        GpuInfo missing = new GpuInfo(Live.NA, Live.NA, Live.NA);
        try {
            EGLDisplay display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            if (display == null || EGL14.EGL_NO_DISPLAY.equals(display)) return missing;
            int[] version = new int[2];
            if (!EGL14.eglInitialize(display, version, 0, version, 1)) return missing;
            try {
                for (int es = 3; es >= 2 && !Thread.currentThread().isInterrupted(); es--) {
                    GpuInfo info = query(display, es);
                    if (info != null) return info;
                }
            } finally {
                EGL14.eglTerminate(display);
            }
        } catch (RuntimeException | LinkageError ignored) {
            // The device may not provide a usable offscreen driver.
        } finally {
            try { EGL14.eglReleaseThread(); } catch (RuntimeException | LinkageError ignored) {}
        }
        return missing;
    }
    private static GpuInfo query(EGLDisplay d, int es) {
        final int es3Bit = 0x0040; // EGL_OPENGL_ES3_BIT_KHR
        int[] attributes = { EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
                EGL14.EGL_RENDERABLE_TYPE, es == 3 ? es3Bit : EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE };
        EGLConfig[] configs = new EGLConfig[1];
        int[] count = new int[1];
        if (!EGL14.eglChooseConfig(d, attributes, 0, configs, 0, 1, count, 0) || count[0] == 0) return null;
        EGLContext ctx = EGL14.eglCreateContext(d, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[]{ EGL14.EGL_CONTEXT_CLIENT_VERSION, es, EGL14.EGL_NONE }, 0);
        if (ctx == null || EGL14.EGL_NO_CONTEXT.equals(ctx)) return null;
        try {
            EGLSurface surface = EGL14.eglCreatePbufferSurface(d, configs[0],
                    new int[]{ EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE }, 0);
            if (surface == null || EGL14.EGL_NO_SURFACE.equals(surface)) return null;
            try {
                if (!EGL14.eglMakeCurrent(d, surface, surface, ctx)) return null;
                try {
                    return new GpuInfo(gl(GLES20.GL_VENDOR), gl(GLES20.GL_RENDERER), gl(GLES20.GL_VERSION));
                } finally {
                    EGL14.eglMakeCurrent(d, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                }
            } finally { EGL14.eglDestroySurface(d, surface); }
        } finally { EGL14.eglDestroyContext(d, ctx); }
    }
}
