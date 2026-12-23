# About GeoSearch

GeoSearch is a **hybrid autocomplete** for places and addresses in Vietnam. While a user types in your application, it searches **your own places** and **VietMap Autocomplete** at the same time and merges both into **one ranked list**.

## Why two sources

<!-- cols: 24 38 38 -->

| | Your own places | VietMap |
|---|---|---|
| Knows | Your shops, customers, warehouses | Streets, addresses and public places of the whole country |
| Does not know | The addresses around them | What only your company knows |
| Returns | Coordinates and all columns of your row | The id for the Place API of VietMap |
| Comes from | Excel, CSV, JSON or PostgreSQL, kept in memory | VietMap Autocomplete v4, with your key |

Your application asks one API and gets both. It does not have to call two services, compare their results or remove duplicates.

## How the hybrid search works

![A search goes to both sources at the same time and comes back as one list](images/hybrid.svg)

1. **Search both at once.** Your places are searched while VietMap is still answering.
2. **Score both alike.** VietMap sends no scores, so GeoSearch rates the results of both sources by the same rules: the words that match, their order, and the distance to the user.
3. **Join duplicates.** A place that both know appears once. It stays yours, with all your columns, and gets the `ref_id` of VietMap. When it is not certain that two results are the same place, both stay.
4. **Return one list.** The best match comes first, whichever source it is from. When both have enough good matches, each keeps at least a quarter of the list.

<!-- cols: 46 54 -->

| When | The list has |
|---|---|
| VietMap is slow, fails, or has no key | Your places alone, and the reason in `vietmap_error` |
| You have no places of your own | The results of VietMap alone |
| The application sends `sources=dataset` or `sources=vietmap` | Only this source |
| The application sends `priority=dataset` | Your places first, then those of VietMap |

The exact rules, with an example of the scores, are in [Architecture](architecture.md#scoring).

## Where it runs

GeoSearch runs on your own computers, and your places stay there. VietMap receives the searched text, the position of the user and the filters, and only when a VietMap key is set.

![GeoSearch and the systems around it](images/architecture-context.svg)

## Which chapter you need

<!-- cols: 34 66 -->

| You | Read |
|---|---|
| Use the web page | [Web page](user-guide.md) |
| Prepare the places | [Your data](data-guide.md) |
| Install and run the server | [Installation and operation](deployment-guide.md), [Settings](configuration-reference.md), [Commands](command-line-reference.md) |
| Build an application with it | [Integration](integration-guide.md), [API reference](api-reference.md) |
| Change GeoSearch itself | [Architecture](architecture.md) |
| Accept the delivery | [Delivery and acceptance](handover.md) |

Addresses such as <http://localhost:8080> are for a browser on the computer that runs GeoSearch. From elsewhere, use the host name and the port of your server.

## Security and limits

- **Changes** need the admin key when one is set. Pages of other web sites cannot change data unless you allow them.
- **Requests** of each client are limited, and so is the size of uploads.
- **Keys and passwords** never appear in answers or in the log. Texts that users search for are not logged.
- **The container** runs without administrator rights and with a read-only file system.

> [!IMPORTANT]
> After the installation no admin key is set, so that the program can be tried at once. Before other people can reach the server, work through [Going live](deployment-guide.md#going-live).

### Known limits

- All places are kept in memory, which sets how many there can be. One file or table can have 1,000,000 rows.
- Files and database rows that are changed outside GeoSearch are read at a restart or on request, not by themselves.
- VietMap returns at most 10 results for one search, without coordinates.
- Typing errors in words with fewer than 4 letters are not corrected.
- The download for macOS is not notarized by Apple. It has to be [allowed once](deployment-guide.md#download).
- There are no user accounts. Everyone who can reach the server can search and see all columns of your places.
