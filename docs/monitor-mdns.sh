#!/bin/bash
#
# mDNS Discovery Monitor for HealthCoach Flatpak
#
# Runs in the background, checking every 60 seconds whether the HealthCoach
# mDNS service is visible via avahi-browse. Logs timestamps when the service
# appears or disappears, and captures diagnostics when it goes missing.
#
# Usage:
#   ./monitor-mdns.sh              # Run in foreground (Ctrl+C to stop)
#   nohup ./monitor-mdns.sh &      # Run in background
#
# Log output: ~/.local/share/healthcoach/mdns-monitor.log

LOG_DIR="$HOME/.local/share/healthcoach"
LOG_FILE="$LOG_DIR/mdns-monitor.log"
CHECK_INTERVAL=60  # seconds between checks
SERVICE_TYPE="_healthcoach-sync._tcp"

# State tracking
PREVIOUS_STATE="unknown"

mkdir -p "$LOG_DIR"

log() {
    echo "$(date '+%Y-%m-%d %H:%M:%S') $*" | tee -a "$LOG_FILE"
}

capture_diagnostics() {
    log "=== DIAGNOSTICS ==="
    
    # Check HealthCoach process
    log "HealthCoach Flatpak process:"
    flatpak list --columns=application,version 2>/dev/null | grep -i healthcoach | while IFS= read -r line; do
        log "  $line"
    done
    
    # Check for HealthCoach PID
    HC_PID=$(pgrep -f "com.lbthomas.healthcoach" 2>/dev/null || true)
    if [ -n "$HC_PID" ]; then
        log "  PID: $HC_PID"
    else
        log "  No HealthCoach process found via pgrep"
    fi
    
    # Check UDP sockets on port 5353
    log "UDP sockets on port 5353:"
    ss -ulnp 'sport = :5353' 2>/dev/null | head -20 | while IFS= read -r line; do
        log "  $line"
    done
    
    # Check if adb is running on port 5353
    if command -v adb &>/dev/null; then
        ADB_PID=$(pgrep -f adb 2>/dev/null || true)
        if [ -n "$ADB_PID" ]; then
            log "  adb is running (PID: $ADB_PID)"
        else
            log "  adb is not running"
        fi
    fi
    
    # Check recent heartbeat log entries
    LOG_PATH="$HOME/.var/app/com.lbthomas.healthcoach/data/healthcoach/healthcoach.log"
    if [ -f "$LOG_PATH" ]; then
        log "Recent heartbeat entries from HealthCoach log (last 10):"
        grep -i "heartbeat" "$LOG_PATH" 2>/dev/null | tail -10 | while IFS= read -r line; do
            log "  $line"
        done
        
        log "Recent mDNS entries from HealthCoach log (last 10):"
        grep -i "mDNS" "$LOG_PATH" 2>/dev/null | tail -10 | while IFS= read -r line; do
            log "  $line"
        done
    else
        log "  HealthCoach log not found at $LOG_PATH"
    fi
    
    # Check avahi-daemon status
    log "Avahi daemon status:"
    if command -v systemctl &>/dev/null; then
        systemctl --user status avahi-daemon 2>/dev/null | head -5 | while read line; do
            log "  $line"
        done
        systemctl status avahi-daemon 2>/dev/null | head -5 | while read line; do
            log "  $line"
        done
    fi
    
    log "=== END DIAGNOSTICS ==="
}

log "=========================================="
log "mDNS Monitor started"
log "Checking for: $SERVICE_TYPE"
log "Interval: ${CHECK_INTERVAL}s"
log "Log file: $LOG_FILE"
log "=========================================="

while true; do
    # Query avahi-browse for the HealthCoach service
    AVAHI_OUTPUT=$(avahi-browse -rt "$SERVICE_TYPE" 2>&1 || true)
    
    if echo "$AVAHI_OUTPUT" | grep -q "HealthCoach synch"; then
        CURRENT_STATE="visible"
        
        if [ "$PREVIOUS_STATE" != "visible" ]; then
            log "✓ SERVICE APPEARED: HealthCoach mDNS service is now visible"
            echo "$AVAHI_OUTPUT" | grep "HealthCoach synch" | head -1 | sed 's/^/  /' | tee -a "$LOG_FILE"
            
            if [ "$PREVIOUS_STATE" = "missing" ]; then
                # Service came back — capture diagnostics to see what changed
                capture_diagnostics
            fi
        fi
    else
        CURRENT_STATE="missing"
        
        if [ "$PREVIOUS_STATE" != "missing" ]; then
            log "✗ SERVICE DISAPPEARED: HealthCoach mDNS service no longer visible"
            capture_diagnostics
        fi
    fi
    
    PREVIOUS_STATE="$CURRENT_STATE"
    sleep "$CHECK_INTERVAL"
done
