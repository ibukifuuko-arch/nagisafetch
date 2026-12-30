package cool.ibukifuuko.nagisafetch;

/** Fixed paths only. Neither caller input nor file contents are evaluated as code. */
final class DeviceProbe {
    static final String SNAPSHOT =
        "emit(){ v=''; if IFS= read -r v < \"$2\" || [ -n \"$v\" ]; then printf '%s=%s\\n' \"$1\" \"$v\"; else return 1; fi; }\n"+
        "if [ -r /proc/stat ]; then while read -r k v; do case \"$k\" in cpu|cpu[0-9]*) printf '%s=%s\\n' \"$k\" \"$v\";; *) break;; esac; done < /proc/stat; else printf 'failure=访问受限\\n'; fi\n"+
        "for c in /sys/devices/system/cpu/cpu[0-9]*; do f=$c/cpufreq; [ -d \"$f\" ] || continue; n=${c##*/}; emit $n.cur $f/scaling_cur_freq || emit $n.cur $f/cpuinfo_cur_freq; emit $n.min $f/cpuinfo_min_freq; emit $n.max $f/cpuinfo_max_freq; done\n"+
        "while read -r k v u; do case \"$k\" in SwapTotal:|SwapFree:) [ \"$u\" = kB ] && printf '%s=%s\\n' \"$k\" \"$v\";; esac; done < /proc/meminfo\n"+
        "emit enforce /sys/fs/selinux/enforce\n"+
        "emit zram /sys/block/zram0/mm_stat\n"+
        "for key in cycle_count charge_full charge_full_design; do emit $key /sys/class/power_supply/battery/$key; done\n"+
        "for z in /sys/class/thermal/thermal_zone[0-9]*; do IFS= read -r kind < \"$z/type\" && IFS= read -r t < \"$z/temp\" && printf 'zone.%s=%s|%s\\n' \"${z##*/}\" \"$kind\" \"$t\"; done\n"+
        "emit gedClock /sys/kernel/ged/hal/current_freqency\n"+
        "emit gedLoad /sys/kernel/ged/hal/gpu_utilization\n"+
        "emit maliHz /sys/class/devfreq/13000000.mali/cur_freq\n"+
        "i=0; while [ \"$i\" -lt 12 ] && IFS= read -r line; do case \"$line\" in '[GPU'*) printf 'gpuStatus%s=%s\\n' \"$i\" \"$line\";; esac; i=$((i+1)); done < /proc/gpufreqv2/gpufreq_status\n"+
        "emit gpuPct /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage\n"+
        "for f in /sys/class/kgsl/kgsl-3d0/devfreq /sys/class/devfreq/*gpu* /sys/class/devfreq/*mali*; do emit gpuHz \"$f/cur_freq\" && { printf 'gpuSource=devfreq\\n'; break; }; done\n"+
        "printf '%s\\n' NF_END\n";
    // The shell parses the whole loop before announcing readiness. Only blank triggers follow.
    static final String PROGRAM="exec 2>/dev/null\n[ \"$(/system/bin/id -u)\" = 0 ] || exit 1\n"+
        "{\nprintf 'NF_READY\\n'\nwhile IFS= read -r trigger; do\n[ -z \"$trigger\" ] || exit 2\nprintf 'NF_ROOT\\n'\n"+SNAPSHOT+"done\nexit 0\n}\n";
    static String receive(java.io.Reader reader,boolean hello)throws java.io.IOException{
        StringBuilder line=new StringBuilder(),frame=new StringBuilder();boolean started=false;
        for(int n=0;n<65536;n++){
            int c=reader.read();if(c<0)throw new java.io.EOFException();
            if(c!='\n'){if(c!='\r')line.append((char)c);continue;}
            String row=line.toString();line.setLength(0);
            if(hello&&row.equals("NF_READY"))return row;
            if(hello)continue;
            if(!started){started=row.equals("NF_ROOT");continue;}
            if(row.equals("NF_ROOT")||row.equals("NF_READY"))throw new java.io.IOException("interrupted frame");
            if(row.equals("NF_END")){
                if(frame.length()==0)break;
                return frame.toString();
            }
            if(row.contains("="))frame.append(row).append('\n');
        }
        throw new java.io.IOException("invalid frame");
    }
}
