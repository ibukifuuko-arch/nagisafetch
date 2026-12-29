package cool.ibukifuuko.nagisafetch;

/** Fixed paths only. Neither caller input nor file contents are evaluated as code. */
final class DeviceProbe {
    static final String SNAPSHOT =
        "emit(){ v=''; if IFS= read -r v < \"$2\" || [ -n \"$v\" ]; then printf '%s=%s\\n' \"$1\" \"$v\"; else return 1; fi; }\n"+
        "if [ -r /proc/stat ]; then while read -r k v; do case \"$k\" in cpu|cpu[0-9]*) printf '%s=%s\\n' \"$k\" \"$v\";; *) break;; esac; done < /proc/stat; else printf 'failure=访问受限\\n'; fi\n"+
        "for c in /sys/devices/system/cpu/cpu[0-9]*; do f=$c/cpufreq; [ -d \"$f\" ] || continue; n=${c##*/}; emit $n.cur $f/scaling_cur_freq || emit $n.cur $f/cpuinfo_cur_freq; emit $n.min $f/cpuinfo_min_freq; emit $n.max $f/cpuinfo_max_freq; done\n"+
        "while read -r k v u; do case \"$k\" in SwapTotal:|SwapFree:) [ \"$u\" = kB ] && printf '%s=%s\\n' \"$k\" \"$v\";; esac; done < /proc/meminfo\n"+
        "emit zram /sys/block/zram0/mm_stat\n"+
        "for key in cycle_count charge_full charge_full_design; do emit $key /sys/class/power_supply/battery/$key; done\n"+
        "for z in /sys/class/thermal/thermal_zone[0-9]*; do IFS= read -r kind < \"$z/type\" && IFS= read -r t < \"$z/temp\" && printf 'zone.%s=%s|%s\\n' \"${z##*/}\" \"$kind\" \"$t\"; done\n"+
        "emit gpuPct /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage\n"+
        "for f in /sys/class/kgsl/kgsl-3d0/devfreq /sys/class/devfreq/*gpu* /sys/class/devfreq/*mali*; do emit gpuHz \"$f/cur_freq\" && break; done\n"+
        "printf '%s\\n' NF_END\n";
    static final String PROGRAM="exec 2>/dev/null\n[ \"$(/system/bin/id -u)\" = 0 ] || exit 1\nwhile IFS= read -r trigger; do\nprintf 'NF_ROOT\\n'\n"+SNAPSHOT+"done\n";
}
