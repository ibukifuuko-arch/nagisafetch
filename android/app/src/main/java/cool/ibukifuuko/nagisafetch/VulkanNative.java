package cool.ibukifuuko.nagisafetch;

import com.sun.jna.Function;
import com.sun.jna.Memory;
import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;
import com.sun.jna.Pointer;
import java.nio.charset.StandardCharsets;

/** Small binding to the public system loader's core Vulkan 1.0 exports. No surface or logical device. */
final class VulkanNative {
    private static final int VK_SUCCESS = 0, VK_INCOMPLETE = 5;
    private static final int VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO = 1;
    // VkPhysicalDeviceProperties: five 32-bit scalars then char deviceName[256].
    // The whole fixed 1.0 structure including limits fits in 1 KiB on Android ILP32/LP64.
    private static final int PROPERTIES_SPACE = 4096, NAME_OFFSET = 5 * 4, NAME_SIZE = 256;

    private static String[] enumerate(Function fn, Pointer device, Memory count) {
        final int stride = NAME_SIZE + 4;
        for (int attempt = 0; attempt < 3 && !Thread.currentThread().isInterrupted(); attempt++) {
            count.setInt(0, -1);
            int rc = fn.invokeInt(new Object[]{device, null, count, null});
            if (rc == VK_INCOMPLETE) continue;
            int capacity = count.getInt(0);
            if (rc != VK_SUCCESS || capacity < 0 || capacity > 4096) return null;
            if (capacity == 0) return new String[0];
            try (Memory buffer = new Memory((long) stride * capacity)) {
                buffer.clear();
                rc = fn.invokeInt(new Object[]{device, null, count, buffer});
                if (rc == VK_INCOMPLETE) continue;
                int actual = count.getInt(0);
                if (rc != VK_SUCCESS || actual < 0 || actual > capacity) return null;
                String[] rows = new String[actual];
                for (int i = 0; i < actual; i++) {
                    long offset = (long) i * stride;
                    rows[i] = VulkanStats.extension(buffer.getByteArray(offset, NAME_SIZE), buffer.getInt(offset + NAME_SIZE));
                    if (rows[i] == null) return null;
                }
                java.util.Arrays.sort(rows);
                return rows;
            }
        }
        return null;
    }

    static synchronized VulkanStats firstDevice() {
        if (Thread.currentThread().isInterrupted()) return null;
        int ptr = Native.POINTER_SIZE;
        if (ptr != 4 && ptr != 8) return null;
        // VkInstanceCreateInfo is 32/64 bytes respectively. Only sType is nonzero:
        // null pApplicationInfo requests 1.0, zero flags, no extensions or layers.
        try (NativeLibrary vk = NativeLibrary.getInstance("vulkan");
             Memory info = new Memory(8L * ptr); Memory out = new Memory(ptr)) {
            Function destroy = vk.getFunction("vkDestroyInstance");
            info.clear(); out.clear(); info.setInt(0, VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO);
            if (vk.getFunction("vkCreateInstance").invokeInt(new Object[]{info, null, out}) != VK_SUCCESS) return null;
            Pointer instance = out.getPointer(0);
            if (instance == null) return null;
            try (Memory count = new Memory(4); Memory properties = new Memory(PROPERTIES_SPACE)) {
                if (Thread.currentThread().isInterrupted()) return null;
                // Request just the first handle. VK_INCOMPLETE means further devices exist.
                out.clear(); count.setInt(0, 1);
                int status = vk.getFunction("vkEnumeratePhysicalDevices").invokeInt(new Object[]{instance, count, out});
                if ((status != VK_SUCCESS && status != VK_INCOMPLETE) || count.getInt(0) != 1) return null;
                Pointer device = out.getPointer(0);
                if (device == null) return null;
                properties.clear();
                vk.getFunction("vkGetPhysicalDeviceProperties").invokeVoid(new Object[]{device, properties});
                byte[] name = properties.getByteArray(NAME_OFFSET, NAME_SIZE);
                int len = 0;
                while (len < name.length && name[len] != 0) len++;
                String label = len == name.length ? null : new String(name, 0, len, StandardCharsets.UTF_8);
                String[] extensions = null;
                try {
                    extensions = enumerate(vk.getFunction("vkEnumerateDeviceExtensionProperties"), device, count);
                } catch (RuntimeException | LinkageError | OutOfMemoryError ignored) { /* Keep valid properties. */ }
                return VulkanStats.measured(properties.getInt(0), properties.getInt(4), label, properties.getInt(8), extensions);
            } finally { destroy.invokeVoid(new Object[]{instance, null}); }
        }
    }
}
