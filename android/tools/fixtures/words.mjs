const ENTITIES = { '&amp;': '&', '&lt;': '<', '&gt;': '>', '&quot;': '"', '&#39;': "'" };

/** The words between the tags of a page. A \0 in the html starts and ends a word of its own. */
export const words = (html) => html.split(/<[^>]*>|\0/)
  .map((t) => t.replace(/\s+/g, ' ').replace(/&\w+;|&#39;/g, (e) => ENTITIES[e]).trim()).filter(Boolean);

/** Changes one place in a script before it runs; stops when the place is gone. */
export function patch(code, from, to) {
  if (code.split(from).length !== 2) throw new Error(`The web app changed: can't find "${from.trim()}" once`);
  return code.replace(from, () => to);
}

/** Puts dates and numbers in the app's English when the web app leaves the choice to the browser. For code run by node:vm. */
export const ENGLISH = `(() => {
  const date = Date.prototype.toLocaleDateString, number = Number.prototype.toLocaleString;
  Date.prototype.toLocaleDateString = function (l, o) { return date.call(this, l && l.length ? l : 'en-GB', o).replace(/^(\\w+), /, '$1 '); };
  Number.prototype.toLocaleString = function (l, o) { return number.call(this, l || 'en-GB', o); };
})()`;
