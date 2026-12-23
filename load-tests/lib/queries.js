// Queries as users type them while looking for places, made from the names and addresses of a places file (CSV with the
// columns Name, Address, Lat and Lng in any case), so that they match the data the server was started with.

/** The same queries in every run, so that runs can be compared. */
export function makeQueries(csv, count = 3000, seed = 7) {
    const lines = csv.replace(/^\uFEFF/, '').split(/\r?\n/).filter((line) => line);
    const header = fields(lines[0]).map((column) => column.trim().toLowerCase());
    const [name, address, lat, lng] = ['name', 'address', 'lat', 'lng'].map((column) => header.indexOf(column));
    if (name < 0) {
        throw new Error('The places file needs a column Name');
    }
    const random = generator(seed);
    const queries = [];
    while (queries.length < count) {
        const row = fields(lines[1 + Math.floor(random() * (lines.length - 1))]);
        const query = typed(row[name], address < 0 ? '' : row[address], random);
        if (!query.text.trim()) {
            continue;
        }
        // Half of the users send where they are, near the place they look for.
        if (!query.expected && lat >= 0 && row[lat] && random() < 0.5) {
            query.focus = `${offset(row[lat], random)},${offset(row[lng], random)}`;
        }
        queries.push(query);
    }
    return queries;
}

function typed(name, address, random) {
    const kind = random();
    if (kind < 0.35) {
        return { text: name.slice(0, 2 + Math.floor(random() * Math.max(1, name.length - 2))) };
    }
    if (kind < 0.55) {
        // The whole name has to be answered by a place of that name first.
        return { text: name, expected: name };
    }
    if (kind < 0.7) {
        return { text: withoutAccents(name).toLowerCase() };
    }
    if (kind < 0.8) {
        return { text: withTypo(name, random) };
    }
    if (kind < 0.9 && address) {
        return { text: address.split(',')[0] };
    }
    const province = address ? address.split(',').pop().trim() : '';
    return { text: `${name} ${province}`.trim() };
}

function withoutAccents(text) {
    return text.normalize('NFD').replace(/[\u0300-\u036f]/g, '').replace(/đ/g, 'd').replace(/Đ/g, 'D');
}

/** Two neighbouring letters swapped in the longest word. */
function withTypo(text, random) {
    const words = text.split(' ');
    const longest = words.reduce((best, word, i) => (word.length > words[best].length ? i : best), 0);
    const word = words[longest];
    if (word.length >= 5) {
        const at = 1 + Math.floor(random() * (word.length - 2));
        words[longest] = word.slice(0, at) + word[at + 1] + word[at] + word.slice(at + 2);
    }
    return words.join(' ');
}

function offset(coordinate, random) {
    return (Number(coordinate) + (random() - 0.5) / 50).toFixed(6);
}

/** The fields of one CSV line, quoted ones included. */
function fields(line) {
    const found = [];
    let field = '';
    let quoted = false;
    for (let i = 0; i < line.length; i++) {
        const c = line[i];
        if (c === '"') {
            if (quoted && line[i + 1] === '"') {
                field += '"';
                i++;
            } else {
                quoted = !quoted;
            }
        } else if (c === ',' && !quoted) {
            found.push(field);
            field = '';
        } else {
            field += c;
        }
    }
    found.push(field);
    return found;
}

/** A small seeded random number generator (mulberry32). */
function generator(seed) {
    let state = seed;
    return () => {
        state = (state + 0x6d2b79f5) | 0;
        let t = Math.imul(state ^ (state >>> 15), 1 | state);
        t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
        return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
    };
}
