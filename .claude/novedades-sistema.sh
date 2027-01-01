#!/usr/bin/env bash
# Al abrir una sesión, en cualquier pieza del sistema: qué cambió en los contratos
# de las demás piezas, qué pedidos esperan aquí y qué respondieron a los nuestros.
# Solo lee GitHub con `gh api`; no hace falta tener los otros repositorios clonados.
# No cambia nada del repositorio. Si algo falla, lo dice y termina bien: una sesión
# nunca se queda sin abrir por esto.
# Uso: novedades-sistema.sh [pieza]   (por omisión, el nombre del repositorio)
#      novedades-sistema.sh --copias  (qué copias de contratos están atrasadas, en todas las piezas)
set -uo pipefail
ORG=Kataliziador
CENTRO="$ORG/palomera-apps"
aqui="$(cd "$(dirname "$0")" && pwd)"
raiz="$(git -C "$aqui" rev-parse --show-toplevel 2>/dev/null || pwd)"
origen="$(git -C "$raiz" remote get-url origin 2>/dev/null || true)"
modo=""; [[ "${1:-}" == --copias ]] && { modo=copias; shift; }
pieza="${1:-$(basename "${origen%.git}")}"
export GH_PROMPT_DISABLED=1

if ! command -v gh >/dev/null 2>&1; then echo "== Novedades del sistema: falta «gh»; no se pudo consultar."; exit 0; fi
# Si GitHub contesta con error, no deja nada en la salida y falla.
api() { local o; o="$(timeout 20 gh api "$@" 2>/dev/null)" || return 1; printf '%s\n' "$o"; }
# Un archivo de la coordinación: el de palomera-apps o, si no se puede leer, la copia local.
del_centro() {
  local f; api -H 'Accept: application/vnd.github.raw' "repos/$CENTRO/contents/herramientas/coordinacion/$1" && return
  for f in "$aqui/$1" "$raiz/herramientas/coordinacion/$1"; do [[ -f "$f" ]] && { cat "$f"; return; }; done
}
# Copias de contratos: cuántos cambios tiene el original después del commit del que salió cada una.
copias() { # copias PIEZA|todas
  local p repo copia orepo original proc base lista n hay=0
  while IFS=$'\t' read -r p repo copia orepo original proc; do
    [[ -z "$p" || "$p" == \#* ]] && continue
    [[ "$1" == todas || "$1" == "$p" ]] || continue
    hay=1
    if [[ "$proc" == - ]]; then
      base="$(api -H 'Accept: application/vnd.github.raw' "repos/$repo/contents/$copia" | head -40 | grep -oE 'commit `[0-9a-f]{7,40}`' | head -1 | tr -dc '0-9a-f `' | cut -d'`' -f2)"
    else
      base="$(api -H 'Accept: application/vnd.github.raw' "repos/$repo/contents/$proc" | tr -d '\n' | grep -oE "\"$(basename "$copia")\": *\{[^}]*" | grep -oE '"commit": *"[0-9a-f]+' | grep -oE '[0-9a-f]+$')"
    fi
    lista="$(api "repos/$orepo/commits?path=$original&per_page=100" --jq '.[]|.sha')"
    if [[ -z "$base" || -z "$lista" ]]; then echo "- No se pudo revisar la copia $repo/$copia."; continue; fi
    n="$(awk -v b="$base" 'index($0,b)==1{print NR-1; f=1; exit} END{if(!f) print "?"}' <<<"$lista")"
    case "$n" in
      0) [[ "$1" == todas ]] && echo "- Al día: $repo/$copia." ;;
      \?) echo "- Copia sin origen claro: $repo/$copia dice salir de $base, que no está entre los últimos cambios de $orepo/$original." ;;
      *) echo "- Copia atrasada: a $repo/$copia le faltan $n cambio(s) de $orepo/$original (salió de $base)." ;;
    esac
  done < <(del_centro copias.tsv)
  (( hay )) || [[ "$1" != todas ]] || echo "- No se pudo leer copias.tsv."
}
hace() { date -u -d "$1 days ago" +%Y-%m-%dT%H:%M:%SZ 2>/dev/null || date -u -v-"$1"d +%Y-%m-%dT%H:%M:%SZ; }

if [[ "$modo" == copias ]]; then echo "== Copias de contratos"; copias todas; exit 0; fi

# Desde cuándo: la última vez que corrió aquí, pero nunca menos de 3 días atrás,
# para que un aviso no se pierda si una sesión abrió y no lo leyó.
marca="$(git -C "$raiz" rev-parse --absolute-git-dir 2>/dev/null)/coordinacion-ultima"
tres="$(hace 3)"; desde="$(hace 14)"
[[ -s "$marca" ]] && desde="$(cat "$marca")"
[[ "$desde" > "$tres" ]] && desde="$tres"

echo "== Novedades del sistema para $pieza (desde ${desde%%T*})"

# La lista de contratos vive en palomera-apps; si no se puede leer, la copia local.
tabla="$(del_centro contratos.tsv)"
if [[ -z "$tabla" ]]; then echo "- No se pudo leer herramientas/coordinacion/contratos.tsv de $CENTRO: falta en su rama principal o «gh» no tiene acceso («gh auth status»)."; exit 0; fi

# El repositorio de esta pieza: el de la tabla (no todas están en la misma cuenta) o el de origin.
yo="$(awk -F'\t' -v p="$pieza" '$1==p{print $2; exit}' <<<"$tabla")"
if [[ -z "$yo" ]]; then yo="$(sed -E 's#\.git$##; s#^.*[/:]([^/:]+/[^/]+)$#\1#' <<<"$origen")"; [[ "${yo#*/}" == "$pieza" ]] || yo="$ORG/$pieza"; fi

# 1. Contratos de otras piezas que esta lee y que cambiaron.
cambios=0; fallos=()
while IFS=$'\t' read -r dueno repo archivo lectores; do
  [[ -z "$dueno" || "$dueno" == \#* || "$dueno" == "$pieza" ]] && continue
  [[ ",$lectores," == *",$pieza,"* || "$lectores" == todos ]] || continue
  if ! salida="$(api "repos/$repo/commits?path=$archivo&since=$desde&per_page=8" \
        --jq '.[] | "    \(.commit.committer.date[:10]) \(.commit.message | split("\n")[0])"')"; then
    fallos+=("$repo"); continue
  fi
  [[ -z "$salida" ]] && continue
  cambios=1; echo "- Cambió $repo/$archivo:"; echo "$salida"
done <<<"$tabla"
(( cambios )) || echo "- Contratos de las demás piezas: sin cambios."
if (( ${#fallos[@]} )); then echo "- No se pudo consultar: $(printf '%s\n' "${fallos[@]}" | sort -u | paste -sd ' ')."; fi

copias "$pieza"

# 2. Pedidos abiertos para esta pieza (etiqueta `pedido`; `apps` es la de antes).
pedidos="$( { api "repos/$yo/issues?state=open&labels=pedido&per_page=30" --jq '.[] | select(.pull_request|not) | "\(.number)\t\(.title)"'
              api "repos/$yo/issues?state=open&labels=apps&per_page=30" --jq '.[] | select(.pull_request|not) | "\(.number)\t\(.title)"'; } | grep -v "^$" | sort -un)"
if [[ -n "$pedidos" ]]; then
  echo "- Pedidos abiertos en $pieza:"; while IFS=$'\t' read -r n t; do echo "    #$n $t"; done <<<"$pedidos"
else echo "- Sin pedidos abiertos en $pieza."; fi

# 3. Lo que esta pieza pidió a otras (etiqueta `de:<pieza>`) y se movió.
otros="$(cut -f2 <<<"$tabla" | grep -v '^#' | grep -vxF "$yo" | sort -u)"
movidos=""
for r in $otros; do
  s="$(api "repos/$r/issues?state=all&labels=de:$pieza&since=$desde&per_page=20" \
        --jq ".[] | \"    $r#\(.number) [\(.state)] \(.title)\"")" || continue
  [[ -n "$s" ]] && movidos+="$s"$'\n'
done
[[ -n "$movidos" ]] && { echo "- Pedidos de $pieza a otras piezas con movimiento:"; printf '%s' "$movidos"; }

# 4. ¿Esta copia del script es la de palomera-apps?
nuevo="$(api -H 'Accept: application/vnd.github.raw' "repos/$CENTRO/contents/herramientas/coordinacion/novedades-sistema.sh")"
if [[ -n "$nuevo" ]] && ! cmp -s <(printf '%s\n' "$nuevo") "$0"; then
  echo "- Hay otra versión de este script en $CENTRO (herramientas/coordinacion): cópiala en su propia rama."
fi

echo "Si algo de esto toca la tarea de hoy, dilo antes de empezar. Reglas: $CENTRO, docs/coordinacion.md."
date -u +%Y-%m-%dT%H:%M:%SZ >"$marca" 2>/dev/null || true
exit 0
