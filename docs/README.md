# How the documentation is built

[GeoSearch-Documentation.pdf](GeoSearch-Documentation.pdf) is built from the Markdown files in `src/`, one for each
chapter. Never edit the PDF.

## Change the documentation

This needs Node.js 22.12 or newer, and Chrome or Edge.

1. Edit `src/<chapter>.md`. When the content changes for readers, raise `version`, set `date` and add an entry on top of
   `revisions` in `src/document.yml`.
2. Build the PDF and look at every page that changed:

   ```bash
   cd docs/build
   npm ci
   npm run build
   ```

3. Run `npm run check`, as the CI does. It fails when something is wider than the page, a link or an image is missing, a
   heading is alone at the end of a page, or the PDF was not built from the current sources.
4. Commit the sources and the PDF together.

`npm run build -- --force` also builds it when nothing changed. When the browser is not found, set `CHROME_PATH` to its
program file. Building the same sources again with the same browser gives the same file.

| Part | Content |
| --- | --- |
| `src/document.yml` | Title page, version, revision history and the order of the chapters |
| `src/*.md` | The chapters |
| `src/values.json` | Values that several chapters use: test results, addresses. In a text: `{{tests}}` |
| `src/images/` | Diagrams as SVG, screenshots as PNG |
| `build/` | The generator, with the letterhead of VIETMAP |
| `prompts/` | The [prompt for AI assistants](prompts/integrate-geosearch.md). `frontend/src/features/integrate/prompt.md` is a copy of it, change both |

The version of the product comes from `backend/pom.xml`. The load test results are in `src/handover.md`
and `load-tests/README.md`.

## Writing

- Use short sentences and simple words: many readers are not native speakers.
- Explain a thing in one place and link to it from the others.
- Write addresses in full, such as `http://localhost:8080/scalar`, and names on the web page as they appear there.
- Run every command and copy its real answer. Use only made-up places, keys and phone numbers.

## Syntax

Normal Markdown, plus:

| Write | To get |
| --- | --- |
| `# Chapter` | The first line of each file. It starts on a new page |
| `## Section`, `### Part` | A number, and for a section an entry in the contents. Either starts on a new page when it would be divided otherwise |
| `> [!NOTE]`, `[!TIP]`, `[!IMPORTANT]`, `[!WARNING]` | A highlighted box |
| ` ```ini title=".env" ` | A code block with a caption |
| `<!-- cols: 30 20 50 -->` above a table | Widths of its columns in percent |
| A table with empty column names | A list of facts |
| `![Caption](images/name.svg)`, or a PNG, alone in a paragraph | A numbered figure. The classes for SVG files are in `build/lib/style.css` |
| `[Limits](data-guide.md#limits)` | A link to another chapter |
| `☐` | A check box |
| `<!-- pagebreak -->` | A new page, for the rare case that the automatic breaks look bad |

The fonts, Be Vietnam Pro and JetBrains Mono, are under the SIL Open Font License. The logo and the letterhead are
trademarks of VIETMAP and are not covered by the license of the source code.
