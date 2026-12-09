import { organizationName } from '../organization-name';

/** A faculty, department or other unit that can be picked, with its parent when the list knows it. */
export interface PickableUnit {
  id: number;
  name: string;
  nameUk: string | null;
  parent?: { id: number; name: string; nameUk: string | null } | null;
}

/** One line of the unit tree: a unit to pick, or the heading of a parent that is not in the list. */
export interface UnitRow {
  key: string;
  id: number;
  label: string;
  depth: number;
  selectable: boolean;
  parentIndex: number;
  names: string;
}

/** A piece of a shown name, marked when it matches the query. */
export interface NameSegment {
  text: string;
  match: boolean;
}

interface Node {
  key: string;
  id: number;
  unit: PickableUnit | null;
  label: string;
  names: string;
  children: Node[];
}

/**
 * The units as an indented tree: each unit under its parent, siblings by name; a parent missing from the list is
 * shown as a heading that cannot be picked, unless it would be the only top line.
 *
 * @param units the units that can be picked
 * @param language the language of the shown names
 * @returns the lines of the tree in display order
 */
export function unitTree(units: readonly PickableUnit[], language: string): UnitRow[] {
  const nodes = new Map<string, Node>();
  const ids = new Set(units.map((unit) => unit.id));
  const node = (
    key: string,
    id: number,
    named: { name: string; nameUk: string | null },
    unit: PickableUnit | null,
  ): Node => ({
    key,
    id,
    unit,
    label: organizationName(named, language),
    names: `${named.name} ${named.nameUk ?? ''}`,
    children: [],
  });
  for (const unit of units) {
    nodes.set(`u${unit.id}`, node(`u${unit.id}`, unit.id, unit, unit));
  }
  const roots: Node[] = [];
  for (const unit of units) {
    const child = nodes.get(`u${unit.id}`) as Node;
    const parent = unit.parent;
    if (!parent) {
      roots.push(child);
      continue;
    }
    const key = ids.has(parent.id) ? `u${parent.id}` : `h${parent.id}`;
    let holder = nodes.get(key);
    if (!holder) {
      holder = node(key, parent.id, parent, null);
      nodes.set(key, holder);
      roots.push(holder);
    }
    holder.children.push(child);
  }
  const rows: UnitRow[] = [];
  const byLabel = (a: Node, b: Node): number => a.label.localeCompare(b.label, language);
  const walk = (level: Node[], depth: number, parentIndex: number): void => {
    for (const item of [...level].sort(byLabel)) {
      rows.push({
        key: item.key,
        id: item.id,
        label: item.label,
        depth,
        selectable: item.unit !== null,
        parentIndex,
        names: item.names,
      });
      walk(item.children, depth + 1, rows.length - 1);
    }
  };
  const lone = roots.length === 1 && roots[0].unit === null;
  walk(lone ? roots[0].children : roots, 0, -1);
  return rows;
}

/**
 * The lines to show for a query: those whose name in either language holds every word, ignoring case and accents,
 * with their parents and the units under them.
 *
 * @param rows the lines of the tree
 * @param query the words typed
 * @returns the lines to show in tree order; all of them for a blank query
 */
export function matchingRows(rows: readonly UnitRow[], query: string): UnitRow[] {
  const words = queryWords(query);
  if (!words.length) {
    return [...rows];
  }
  const matched = rows.map((row) => {
    const text = folded(`${row.label} ${row.names}`);
    return words.every((word) => text.includes(word));
  });
  const shown = rows.map((row, index) => {
    for (let at = index; at >= 0; at = rows[at].parentIndex) {
      if (matched[at]) {
        return true;
      }
    }
    return false;
  });
  rows.forEach((row, index) => {
    if (matched[index]) {
      for (let at = row.parentIndex; at >= 0; at = rows[at].parentIndex) {
        shown[at] = true;
      }
    }
  });
  return rows.filter((_, index) => shown[index]);
}

/**
 * A name cut into pieces, the parts that hold a word of the query marked, ignoring case and accents.
 *
 * @param name the shown name
 * @param query the words typed
 * @returns the pieces in order; one unmarked piece when nothing matches
 */
export function nameSegments(name: string, query: string): NameSegment[] {
  const words = queryWords(query);
  const characters = name.match(/\P{M}\p{M}*|\p{M}/gu) ?? [];
  const origin: number[] = [];
  let text = '';
  characters.forEach((character, index) => {
    const piece = folded(character);
    text += piece;
    for (let count = 0; count < piece.length; count++) {
      origin.push(index);
    }
  });
  const marked = characters.map(() => false);
  for (const word of words) {
    for (let at = text.indexOf(word); at >= 0; at = text.indexOf(word, at + 1)) {
      for (let offset = 0; offset < word.length; offset++) {
        marked[origin[at + offset]] = true;
      }
    }
  }
  const segments: NameSegment[] = [];
  characters.forEach((character, index) => {
    const last = segments.at(-1);
    if (last && last.match === marked[index]) {
      last.text += character;
    } else {
      segments.push({ text: character, match: marked[index] });
    }
  });
  return segments;
}

function queryWords(query: string): string[] {
  return folded(query).split(/\s+/).filter(Boolean);
}

function folded(text: string): string {
  return text.normalize('NFD').replace(/\p{M}/gu, '').toLowerCase();
}
