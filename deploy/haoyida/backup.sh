#!/usr/bin/env bash
# Full logical backup for the HaoYiDa jshERP dev deployment.
# Run as root so mysqldump can use the local MySQL auth_socket account.
set -euo pipefail

DB="${HAOYIDA_DB:-jsh_erp}"
BACKUP_ROOT="${HAOYIDA_BACKUP_ROOT:-/var/backups/haoyida}"
STAMP="${1:-$(date +%Y%m%d-%H%M%S)}"
OUT="${BACKUP_ROOT}/${STAMP}"

install -d -m 700 "${BACKUP_ROOT}"
install -d -m 700 "${OUT}"

# Consistent InnoDB snapshot, no tablespaces (avoids needing PROCESS privilege).
mysqldump --single-transaction --quick --routines --triggers --events \
  --hex-blob --default-character-set=utf8mb4 --no-tablespaces "${DB}" \
  | gzip -9 > "${OUT}/jsh_erp.sql.gz"
chmod 600 "${OUT}/jsh_erp.sql.gz"
gzip -t "${OUT}/jsh_erp.sql.gz"

# Runtime files include application.yml (contains the DB/Redis passwords) and
# uploaded files. Keep the whole archive root-only.
FILES=()
for p in opt/huaxia opt/jshERP etc/nginx/sites-available/huaxia.conf etc/systemd/system/huaxia-backend.service; do
  if [ -e "/${p}" ]; then FILES+=("${p}"); fi
done
if [ "${#FILES[@]}" -gt 0 ]; then
  tar --exclude='huaxia/logs' --exclude='huaxia/backups' -C / -czf "${OUT}/runtime-files.tar.gz" "${FILES[@]}"
  chmod 600 "${OUT}/runtime-files.tar.gz"
fi

(cd "${OUT}" && sha256sum jsh_erp.sql.gz runtime-files.tar.gz > SHA256SUMS)
chmod 600 "${OUT}/SHA256SUMS"

echo "BACKUP_DIR=${OUT}"
du -sh "${OUT}"
