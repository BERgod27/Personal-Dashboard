// The Uni page as modules/uni/panel.js draws it, as the words on it from top to bottom.
import { readFileSync } from 'node:fs';
import { defaultTimetableState, renderUni } from '../../../modules/uni/panel.js';

const sample = JSON.parse(readFileSync(new URL('../../../modules/uni/sample/uni.sample.json', import.meta.url)));
for (const source of Object.values(sample.sources)) delete source.data; // the same classes again

// What real data also has: weekends, classes at the same time, missing names, sources that failed.
const lesson = (day, start, end, fields) => ({ id: `${day}${start}`, start: `${day}T${start}+01:00`, end: `${day}T${end}+01:00`, ...fields });
const odd = {
  generated_at: null,
  classes: [
    lesson('2026-10-10', '09:00', '11:00', { course: 'AM', type: 'T', room: 'B001', teacher: 'JMS', teacher_name: 'João Silva', group: '3LEIC01' }),
    lesson('2026-10-07', '14:00', '16:00', { course: 'ES', type: 'TP', room: null, teacher: null, course_name: 'From a class' }),
    lesson('2026-10-07', '15:00', '16:30', { course: 'XX', type: 'ZZ', room: 'B1', teacher: 'ABC' }),
    lesson('2026-10-07', '08:00', '09:00', { course: 'ES', type: null, room: 'B2', course_name: 'Another name' }),
  ],
  courses: [
    { acronym: 'AM', code: 'L1', name: 'Análise', ects: 7.5, semester: '1S', year: 1, grade: 15 },
    { acronym: null, code: 'L2', name: 'Sem sigla', ects: null, semester: null, year: null, grade: null },
    { acronym: 'AM', code: 'L3', name: 'Análise, repetida', ects: 6, semester: null, year: 2, grade: '' },
  ],
  exams: [
    { course: 'AM', course_name: null, season: 'MT', start: '2026-10-07T14:00+01:00', end: '2026-10-07T16:00+01:00', rooms: ['B1', 'B2'] },
    { course: null, course_name: 'Física', season: 'QQ', season_name: 'Outra época', start: '2026-10-09T00:00+01:00', end: '2026-10-10T00:00+01:00', all_day: true, rooms: [] },
    { course: 'ES', course_name: 'From an exam', season: 'ER', start: '2026-10-08T09:00+01:00', end: '2026-10-08T10:00+01:00' },
    ...[11, 12, 13, 14].map((d) => ({ course: 'ES', season: 'EC', start: `2026-12-${d}T09:00+00:00`, end: `2026-12-${d}T10:00+00:00` })),
  ],
  deadlines: [
    { title: 'Missed', course: 'ES', due: '2026-10-06T12:00+01:00', url: 'javascript:alert(1)' },
    { title: 'Missed long ago', course: 'ES', due: '2026-10-01T12:00+01:00' },
    { title: 'In minutes', course: 'YY', due: '2026-10-07T15:20+01:00', url: 'https://example.com/a?b=1&c=2' },
    { title: 'In hours', course: null, due: '2026-10-07T23:59+01:00', url: 'http://example.com/' },
    { title: 'Tomorrow', course: 'AM', due: '2026-10-08T17:00+01:00' },
    { title: 'Too far', course: 'AM', due: '2026-10-29T17:00+01:00' },
  ],
  profile: { name: 'Ana de Sousa e Melo', number: 'UP2020', programmes: [{ name: '', acronym: 'M.X', year: 'Mobility' }], faculties: ['feup', 'fcup'] },
  finance: { fees: { balance: '', balance_value: null, next_due: null, unpaid: [
    { description: 'Late', deadline: '2026-10-01', amount_due: 1234.5 }, { description: 'No date', deadline: null, amount_due: null },
  ] }, print_balance: null },
  sources: {
    sigarra: { ok: false, error: 'Wrong password.', synced_at: '2026-10-01T10:00+01:00' }, moodle: { ok: true, warnings: ['the calendar', 'the names'] },
    manual: { ok: false, error: 'Line 2 is not a class.', synced_at: null },
  },
};
const bare = { classes: [], profile: null, finance: { fees: { balance_value: 12, unpaid: [] }, print_balance: '2,00 €' } };

const ENTITIES = { '&amp;': '&', '&lt;': '<', '&gt;': '>', '&quot;': '"', '&#39;': "'" };
/** The words between the tags, with the colour and state classes of what they are in. */
function words(html) {
  return html.replace(/<svg[\s\S]*?<\/svg>/g, '')
    .replace(/<div class="u-card u-week"[\s\S]*?<\/section>/, '')   // the same classes once more, for wide screens
    .replace(/<a href="([^"]*)"[^>]*>/g, '\0$1\0')
    .replace(/<article class="([^"]*)"[^>]*>/g, (_, c) => `\0${c.split(' ').filter((x) => /^(cc|is)-/.test(x)).join(' ')}\0`)
    .split(/<[^>]*>|\0/).map((t) => t.replace(/\s+/g, ' ').replace(/&\w+;|&#39;/g, (e) => ENTITIES[e]).trim()).filter(Boolean);
}

/** One page for each time and, when given, each day picked in the timetable. */
export default function uni() {
  const real = Date.prototype.toLocaleDateString;
  Date.prototype.toLocaleDateString = function (locale, options) { return real.call(this, locale.length ? locale : 'en-GB', options); };
  const page = (data, now, day) => {
    const at = new Date(now);
    const state = day ? { week: day[0], day: day[1] } : defaultTimetableState(data, at);
    return { now, day: state.day, words: words(renderUni(data, { now: at, state })) };
  };
  const pages = [
    { data: sample, pages: [page(sample, '2026-09-29T11:20'), page(sample, '2026-10-02T10:05'), page(sample, '2026-09-28T08:29', ['2026-09-28', '2026-10-01']), page(sample, '2027-01-11T09:30')] },
    { data: odd, pages: [page(odd, '2026-10-07T15:10'), page(odd, '2026-10-10T08:00'), page(odd, '2026-10-11T12:00'), page(odd, '2026-10-07T07:00', ['2026-10-05', '2026-10-11'])] },
    { data: bare, pages: [page(bare, '2026-10-07T15:10')] },
  ];
  Date.prototype.toLocaleDateString = real;
  return pages;
}
