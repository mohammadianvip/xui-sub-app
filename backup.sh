#!/bin/sh
# Make a single portable archive of all app data.
tar czf "xui-sub-backup-$(date +%F).tar.gz" data && echo "done"
