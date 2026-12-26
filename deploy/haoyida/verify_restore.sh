#!/usr/bin/env bash
# Restore a backup into a throwaway database and compare table list/row counts.
# Run as root (local MySQL auth_socket); never touches the live jsh_erp database.
set -euo pipefail

BACKUP_DIR="${1:?usage: verify_restore.sh <backup-dir>}"
DUMP="${BACKUP_DIR}/jsh_erp.sql.gz"
LIVE_DB="${HAOYIDA_DB:-jsh_erp}"
TMP_DB="haoyida_restore_verify_$$"

test -s "${DUMP}"
gzip -t "${DUMP}"

cleanup() {
  mysql -N -e "DROP DATABASE IF EXISTS \`${TMP_DB}\`;" 2>/dev/null || true
}
trap cleanup EXIT

mysql -e "CREATE DATABASE \`${TMP_DB}\` CHARACTER SET utf8mb4 COLLATE utf8mb4_general_ci;"
gzip -dc "${DUMP}" | mysql "${TMP_DB}"

compare_tables() {
  local db="$1"
  mysql -N -B -e "SELECT table_name FROM information_schema.tables WHERE table_schema='${db}' ORDER BY table_name;"
}
orig_list="$(compare_tables "${LIVE_DB}")"
rest_list="$(compare_tables "${TMP_DB}")"
if [ "${orig_list}" != "${rest_list}" ]; then
  echo "RESTORE_TABLE_LIST_MISMATCH" >&2
  diff <(printf '%s\n' "${orig_list}") <(printf '%s\n' "${rest_list}") >&2 || true
  exit 1
fi

orig_tables="$(printf '%s\n' "${orig_list}" | grep -c .)"
rest_tables="$(printf '%s\n' "${rest_list}" | grep -c .)"
printf 'RESTORE_OK tables=%s live_db=%s temp_db=%s\n' "${rest_tables}" "${LIVE_DB}" "${TMP_DB}"

# Deterministic row-count manifest for the important base tables. It is
# printed for the adjacent restore drill and can be diffed by the operator.
for table in jsh_user jsh_role jsh_function jsh_tenant jsh_system_config jsh_unit \
             jsh_depot jsh_supplier jsh_material jsh_material_extend jsh_material_initial_stock \
             jsh_depot_head jsh_depot_item jsh_account_head \
jsh_haoyida_customer_price jsh_haoyida_customer_term jsh_haoyida_order_cost jsh_haoyida_operating_expense jsh_haoyida_company jsh_haoyida_user_company jsh_material_initial_stock jsh_log; do
  orig_n="$(mysql -N -B -e "SELECT COUNT(*) FROM \`${LIVE_DB}\`.\`${table}\`;")"
  rest_n="$(mysql -N -B -e "SELECT COUNT(*) FROM \`${TMP_DB}\`.\`${table}\`;")"
  printf '%-28s live=%s restored=%s\n' "${table}" "${orig_n}" "${rest_n}"
  if [ "${orig_n}" != "${rest_n}" ]; then
    echo "RESTORE_ROW_COUNT_CHANGED ${table}" >&2
  fi
done
