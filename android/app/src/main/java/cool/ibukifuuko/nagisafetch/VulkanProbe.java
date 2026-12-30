package cool.ibukifuuko.nagisafetch;

import android.content.pm.FeatureInfo;
import android.content.pm.PackageManager;

/** Called on a detail worker. Never derive Vulkan data from a GL context. */
final class VulkanProbe {
    static VulkanStats declared(PackageManager pm) {
        try {
            FeatureInfo[] features = pm.getSystemAvailableFeatures();
            if (features != null) for (FeatureInfo f : features) {
                if (f != null && PackageManager.FEATURE_VULKAN_HARDWARE_VERSION.equals(f.name))
                    return VulkanStats.declared(f.version);
            }
        } catch (RuntimeException ignored) { }
        return VulkanStats.declared(0);
    }
    static VulkanStats query() {
        try { return VulkanNative.firstDevice(); }
        catch (RuntimeException | LinkageError | OutOfMemoryError unavailable) { return null; }
    }
}
