#!/system/bin/sh
# Run with the paired developer shell and the Aura Pointer debug/test APKs installed.
set -u
seconds=${1:-180}
case "$seconds" in ''|*[!0-9]*) echo 'Expected a duration in seconds.' >&2; exit 2 ;; esac
if [ "$seconds" -lt 1 ] || [ "$seconds" -gt 600 ]; then
    echo 'Duration must be between 1 and 600 seconds.' >&2
    exit 2
fi

mouse_name='Aura Puck Motion Mouse'
runner='dev.aurapointer.prototype.test/dev.aurapointer.MotionTestRunner'
has_mouse() {
    dumpsys input | grep -E "Device [0-9]+: $mouse_name$" >/dev/null
}

if has_mouse; then
    echo 'A puck pointer session is already active.' >&2
    exit 1
fi

set -o pipefail
{
    # Standard three-button mouse descriptor with signed relative X/Y axes.
    printf '{"id":1,"command":"register","name":"%s","vid":4617,"pid":1,"bus":"usb","descriptor":[5,1,9,2,161,1,9,1,161,0,5,9,25,1,41,3,21,0,37,1,149,3,117,1,129,2,149,1,117,5,129,3,5,1,9,48,9,49,21,129,37,127,117,8,149,2,129,6,192,192]}\n' "$mouse_name"
    attempts=0
    until has_mouse; do
        attempts=$((attempts + 1))
        if [ "$attempts" -ge 20 ]; then
            echo 'Mouse registration failed.' >&2
            exit 1
        fi
        sleep .15
    done
    echo 'Puck mouse registered.' >&2
    am instrument -w -r -e seconds "$seconds" "$runner" | awk '
        function signedByte(delta) {
            if (delta > 127) delta = 127
            if (delta < -127) delta = -127
            return delta < 0 ? delta + 256 : delta
        }
        /^INSTRUMENTATION_STATUS: motion=-?[0-9]+ -?[0-9]+$/ {
            sub(/^.*motion=/, "")
            printf "{\"id\":1,\"command\":\"report\",\"report\":[0,%d,%d]}\n", signedByte($1), signedByte($2)
            fflush()
            reports++
        }
        /^INSTRUMENTATION_STATUS: samples=/ {
            sub(/^.*samples=/, "")
            printf "samples=%d movement_reports=%d\n", $1, reports > "/dev/stderr"
            fflush("/dev/stderr")
        }
        /^INSTRUMENTATION_CODE: -1$/ { success = 1 }
        END { if (!success) { print "Motion test did not finish successfully." > "/dev/stderr"; exit 1 } }
    '
} | hid -
