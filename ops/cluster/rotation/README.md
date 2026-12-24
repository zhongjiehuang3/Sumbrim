# Private entry and database log rotation

[简体中文](README.zh-CN.md)

The Nginx master and its existing workers can continue writing to an open audit file while new workers adopt a fresh one. The admission checker must see a single root-owned file with mode 0600 throughout each integrity check. The parent directory and its audit-history subdirectory are root-only (0700).

## Installation

Use the same release on both hosts. Update server 2 first, verify it, then update server 1.

1. Check that both entries are healthy. Preserve the current host-specific routes, static file list and mobile routing. Apply only the shared directory lock in `../lab_entry.py` to the reviewed installed checker. Confirm the checker still verifies the owner, mode, link count, file identity and fsync. A future checker update must retain the lock.
2. Install `rotate_audit.py` under `/usr/local/lib/application-cluster/` as root, mode 0700. Install the service and timer templates from this directory under `/etc/systemd/system/` as root, mode 0644. On AWS, remove `92-avenlurio-diagnostic-log.conf` from the admission drop-ins only after confirming the retired handshake diagnostic has no active references. Use a dedicated directory if diagnostics return.
3. On server 2 only, install `zh-mysql-error` as root, mode 0644 in `/etc/logrotate.d/`. Check for overlapping policies with `logrotate -d /etc/logrotate.conf`. This host uses MySQL Community Server with SIGUSR1 support. The hook signals only the service's main process and verifies that its standard error points to the new inode. It requires no database password. Retain 90 nonempty daily rotations, delaying compression by one cycle. Leave the database on server 1 disabled.
4. Reload systemd. During initial migration, stop Nginx on the current host, restart application admission and start Nginx. Wait for two fresh rounds of all four admissions and Stable monitoring. Verify the local HTTPS endpoints and database health. Start `entry-audit-rotation.service` once and check that the current file grows. Enable and start `entry-audit-rotation@1.timer` on server 1 or `entry-audit-rotation@2.timer` on server 2. Confirm the next trigger and recheck both hosts. Keep only one timer instance per host.

## Operation

The daily timers run at 01:17 and 02:17 UTC respectively, with missed runs caught up at startup. A Linux atomic exchange under an exclusive lock on the private directory preserves both files and prevents a gap in the live path. The checker holds the matching shared lock during validation. The lock is released before a graceful reload. A retry checks whether the master has adopted the right file without rotating twice that UTC day. Archives in `audit-history/YYYY-MM-DD.jsonl` remain private for at least 90 days from both rotation and last write. Archives are live audit records and contain no additional copy of the stream.

Check the service journal after a failure. Verify permissions, free space and the master writer before retrying. Never truncate an active file, signal Nginx with USR1 or include this stream in the general logrotate wildcard. If reverting, stop and disable the timer before reverting the checker. Retain all current and historical records.
