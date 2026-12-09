import { matchingRows, nameSegments, PickableUnit, unitTree } from './unit-tree';

const PHYSICS: PickableUnit = { id: 1, name: 'Faculty of Physics', nameUk: 'Фізичний факультет' };
const HISTORY: PickableUnit = { id: 2, name: 'Faculty of History', nameUk: 'Історичний факультет' };
const OPTICS: PickableUnit = {
  id: 11,
  name: 'Department of Optics',
  nameUk: 'Кафедра оптики',
  parent: PHYSICS,
};
const ARCHIVES: PickableUnit = {
  id: 21,
  name: 'Department of Archives',
  nameUk: 'Кафедра архівознавства',
  parent: HISTORY,
};
const ACOUSTICS: PickableUnit = {
  id: 12,
  name: 'Department of Acoustics',
  nameUk: 'Кафедра акустики',
  parent: PHYSICS,
};

describe('unitTree', () => {
  it('ac1_puts_each_unit_under_its_parent_siblings_by_name', () => {
    const rows = unitTree([OPTICS, PHYSICS, ARCHIVES, HISTORY, ACOUSTICS], 'en');

    expect(rows.map((row) => [row.label, row.depth])).toEqual([
      ['Faculty of History', 0],
      ['Department of Archives', 1],
      ['Faculty of Physics', 0],
      ['Department of Acoustics', 1],
      ['Department of Optics', 1],
    ]);
    expect(rows.every((row) => row.selectable)).toBe(true);
  });

  it('ac1_shows_a_parent_missing_from_the_list_as_a_heading_that_cannot_be_picked', () => {
    const rows = unitTree([OPTICS, ACOUSTICS, ARCHIVES], 'uk');

    expect(rows.map((row) => [row.label, row.depth, row.selectable])).toEqual([
      ['Історичний факультет', 0, false],
      ['Кафедра архівознавства', 1, true],
      ['Фізичний факультет', 0, false],
      ['Кафедра акустики', 1, true],
      ['Кафедра оптики', 1, true],
    ]);
  });

  it('leaves out a heading that would be the only top line', () => {
    const university = { id: 100, name: 'University', nameUk: 'Університет' };
    const rows = unitTree([{ ...PHYSICS, parent: university }, OPTICS], 'en');

    expect(rows.map((row) => [row.label, row.depth])).toEqual([
      ['Faculty of Physics', 0],
      ['Department of Optics', 1],
    ]);
  });

  it('keeps a flat list flat', () => {
    const rows = unitTree(
      [
        { ...OPTICS, parent: null },
        { ...ARCHIVES, parent: undefined },
      ],
      'en',
    );

    expect(rows.map((row) => row.depth)).toEqual([0, 0]);
  });
});

describe('matchingRows', () => {
  const rows = unitTree([PHYSICS, HISTORY, OPTICS, ARCHIVES, ACOUSTICS], 'en');

  it('shows every line for a blank query', () => {
    expect(matchingRows(rows, '  ')).toHaveLength(5);
  });

  it('ac1_keeps_the_parent_of_a_match', () => {
    expect(matchingRows(rows, 'opt').map((row) => row.label)).toEqual([
      'Faculty of Physics',
      'Department of Optics',
    ]);
  });

  it('ac1_matches_the_other_language_and_ignores_accents_and_case', () => {
    expect(matchingRows(rows, 'АРХІВ').map((row) => row.id)).toEqual([2, 21]);
    expect(matchingRows(rows, 'кафедра акустики').map((row) => row.id)).toEqual([1, 12]);
  });

  it('shows the units under a matching parent', () => {
    expect(matchingRows(rows, 'physics').map((row) => row.id)).toEqual([1, 12, 11]);
  });

  it('shows nothing when nothing matches', () => {
    expect(matchingRows(rows, 'chemistry')).toEqual([]);
  });
});

describe('nameSegments', () => {
  it('ac1_marks_each_word_of_the_query', () => {
    expect(nameSegments('Department of Optics', 'opt dep')).toEqual([
      { text: 'Dep', match: true },
      { text: 'artment of ', match: false },
      { text: 'Opt', match: true },
      { text: 'ics', match: false },
    ]);
  });

  it('marks letters with accents typed without them', () => {
    const name = 'Кафедра й'.normalize('NFD');

    expect(nameSegments(name, 'и').filter((segment) => segment.match)).toEqual([
      { text: 'й'.normalize('NFD'), match: true },
    ]);
  });

  it('returns one unmarked piece without a query', () => {
    expect(nameSegments('Кафедра оптики', '')).toEqual([{ text: 'Кафедра оптики', match: false }]);
  });
});
