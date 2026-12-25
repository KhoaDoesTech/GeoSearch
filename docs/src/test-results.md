# Test results

## Automated tests

All {{tests}} automated tests of the server passed. They cover {{coverage}} of its code.

## Search quality

Users see about five lines while they type, and pick one. So these tests ask, in this order:

1. Is the right place among the first five lines?
2. Does a good result of VietMap ever get lost?
3. Is a place that both sources have in the list only once?

They use five lists of 52 to 59 places each: dental clinics, a parcel service, motorbike dealers, a property manager and a travel company. Each has 45 searches, 225 together, as people type them on a phone: unfinished, without accents, with typing errors, by address, by kind or in English. For 9 of them neither source has the place, so the table counts the other 216. All are made up, also the answers of VietMap, so real results can differ. AI assistants wrote them without knowing how GeoSearch works. The numbers are those of the first run, so nothing was tuned to them.

![Searches with the right place among the first five lines](images/search-quality.svg)

<!-- cols: 46 18 18 18 -->

| Of 216 searches | GeoSearch | VietMap alone | Your places alone |
|---|--:|--:|--:|
| Right place among the first five lines (Success@5) | 97% | 74% | 71% |
| Right place in the first line (Success@1) | 85% | 59% | 69% |
| Mean reciprocal rank (MRR): 1 for the first line, 1/2 for the second, 1/3 for the third | 0.90 | 0.66 | 0.70 |

- **Nothing of VietMap was lost.** Whenever VietMap alone had the right place among its first five lines, GeoSearch had it there too. The lines of VietMap kept their order.
- **Duplicates.** 179 times, both sources had the same place. 90 of them were joined and 89 were shown twice, most often because the list had no brand in its [names](data-guide.md#names). One result was joined with the wrong place, another business with the same name in the same street.

## Load tests

The load tests were run with k6 on an Intel Core i5-12400 (6 cores) with 16 GB of memory, Windows 11 and Java 21. k6 ran on the same computer, so a separate server reaches more. Each row is the median of three runs after a warm-up. The tests search your own places only, except those with both sources. There, a program that returns ten matching places after 60 ms took the place of VietMap, because the real one was not called. So of their times, about 60 ms are the wait for VietMap.

- **300 searches per second** is a steady load for one minute.
- **32 users without pauses** send the next search as soon as they have the answer. This shows the most that the computer can do.
- **Searches while places change** sends 100 searches per second while 10 places are added and deleted again and again.

<!-- cols: 11 32 15 11 11 11 9 -->

| Places | Test | Searches per second | Median | 95% under | 99% under | Failed |
|--:|---|--:|--:|--:|--:|--:|
| 10,000 | 300 searches per second | 300 | 1.5 ms | 6.3 ms | 8.8 ms | 0% |
| 10,000 | 300 searches per second, both sources | 300 | 62.1 ms | 69.3 ms | 75.8 ms | 0% |
| 10,000 | 32 users without pauses | 2,621 | 12.0 ms | 24.1 ms | 30.5 ms | 0% |
| 10,000 | Searches while places change | 101 | 2.9 ms | 5.8 ms | 7.5 ms | 0% |
| 100,000 | 300 searches per second | 300 | 6.6 ms | 20.5 ms | 32.1 ms | 0% |
| 100,000 | 300 searches per second, both sources | 300 | 63.2 ms | 74.1 ms | 82.9 ms | 0% |
| 100,000 | 32 users without pauses | 826 | 37.0 ms | 63.9 ms | 86.4 ms | 0% |
| 100,000 | Searches while places change | 101 | 5.6 ms | 13.2 ms | 24.4 ms | 0% |

For comparison, 50 people who type at the same moment, with 5 searches per second each, make 250 searches per second. With 10,000 places in a CSV file, the server is ready 8 s after its start, with 100,000 places after 17 s.
