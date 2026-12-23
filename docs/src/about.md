# About GeoSearch

GeoSearch is a server with a REST API. It finds addresses and places while a user types in your application, and returns your own places and those of VietMap in **one ranked list**.

It runs on your own computers, and your places stay there. VietMap receives the searched text, the position of the user and the filters, and only when a VietMap key is set.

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
