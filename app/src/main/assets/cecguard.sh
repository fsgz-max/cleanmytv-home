#!/system/bin/sh
# cecguard (CleanMyTV Home): keeps the HDMI-CEC service from heating the box.
#
# On the A95X R3 (RK3328) the vendor's CEC service sometimes spins: its HdmiCecThread polls in a loop that
# never sleeps and holds one core flat out, which also keeps every core at full clock. Over ten days it
# averaged 72% of a core; it happens while the TV is off. This kernel can't cap a thread's CPU time
# (no CFS bandwidth), so while the thread spins, the service is paused nine tenths of the time
# (SIGSTOP / SIGCONT). CEC messages wait in the kernel's queue and are handled in the next 0.1 s window.
# As soon as the thread calms down it is left alone. Home starts this once per boot, as root.
#
# State for Home: /data/local/tmp/cecguard.state ("calm" or "holding"); log: /data/local/tmp/cecguard.log
SVC=${CECGUARD_SVC:-android.hardware.tv.cec@1.0-service} # the override is for testing with a stand-in
DIR=${CECGUARD_DIR:-/data/local/tmp}
STATE=$DIR/cecguard.state
LOG=$DIR/cecguard.log
echo $$ > $DIR/cecguard.pid

log() {
    echo "$(date '+%m-%d %H:%M:%S') $*" >> $LOG
    if [ "$(wc -c < $LOG)" -gt 65536 ]; then tail -n 300 $LOG > $LOG.tmp && mv $LOG.tmp $LOG; fi
    chmod 644 $LOG
}
say() { echo "$1" > $STATE; chmod 644 $STATE; }
temp() { cat /sys/class/thermal/thermal_zone0/temp 2>/dev/null; }

# The CEC thread's CPU time in ticks (100 a second): utime + stime of /proc/<pid>/task/<tid>/stat.
ticks() {
    set -- $(cat /proc/$1/task/$2/stat 2>/dev/null)
    [ $# -ge 15 ] && echo $(( ${14} + ${15} ))
}
cec_thread() {
    for t in /proc/$1/task/*; do
        [ "$(cat $t/comm 2>/dev/null)" = HdmiCecThread ] && { echo ${t##*/}; return; }
    done
}

P=""
# Never leave the service paused, whatever ends this script.
trap '[ -n "$P" ] && kill -CONT $P 2>/dev/null; say calm; exit 0' INT TERM HUP
say calm
log "start (pid $$)"

while :; do
    set -- $(pidof $SVC); P=${1:-} # one process, even if the name matches more
    T=""
    [ -n "$P" ] && T=$(cec_thread $P)
    if [ -z "$T" ]; then sleep 60; continue; fi
    kill -CONT $P 2>/dev/null # a guard that died mid-pause left it stopped
    a=$(ticks $P $T); sleep 5; b=$(ticks $P $T)
    if [ -z "$a" ] || [ -z "$b" ]; then continue; fi
    if [ $((b - a)) -lt 250 ]; then sleep 25; continue; fi

    # Over half a core for 5 s: hold it back.
    log "spinning: $((b - a)) of 500 ticks in 5 s, $(temp) mC; holding it back"
    say holding
    held=0
    while :; do
        a=$(ticks $P $T)
        i=0
        while [ $i -lt 10 ]; do
            kill -STOP $P 2>/dev/null || break
            sleep 0.9
            kill -CONT $P 2>/dev/null
            sleep 0.1
            i=$((i + 1))
        done
        b=$(ticks $P $T)
        [ -z "$a" ] || [ -z "$b" ] && break
        held=$((held + 10))
        # Ten 0.1 s windows: a spinning thread uses about 100 ticks in them, a calm one next to none.
        [ $((b - a)) -lt 30 ] && break
        [ $((held % 600)) -eq 0 ] && log "still holding after $((held / 60)) min, $(temp) mC"
    done
    kill -CONT $P 2>/dev/null
    log "calm again after $held s, $(temp) mC"
    say calm
done
