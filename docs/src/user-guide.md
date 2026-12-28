# Web page

The web page of GeoSearch finds places and addresses in your own data and in VietMap at the same time. It also shows and changes your own data. You only need a browser and the address of the page, which your administrator gives you. On the computer that runs GeoSearch it is usually <http://localhost:8080>. Your phone needs another one, see [On a phone](#on-a-phone).

The page is in Vietnamese. This chapter names every button as it appears there. The menu has three areas:

| Area | What you do there |
|---|---|
| **Tìm kiếm** | Find a place, copy its address or coordinates |
| **Dữ liệu** | See the state of your data, load files, add places |
| **Tích hợp** | For developers: try the API, tune the ranking, copy a prompt for an AI assistant |

## First start

A new server has no places. The start page shows under **Kết quả lấy từ đâu** the two sources of the results and what is missing:

![The start page of a new server](images/page-start.png)

- **Dữ liệu riêng:** press **Nạp file** and choose your file, or the sample [places-basic.xlsx]({{repository}}/raw/main/backend/import/samples/places-basic.xlsx) with 100 made-up places. **Tải file mẫu** gives you a small file to fill in. After that, press one of the examples under **Tìm thử trong dữ liệu của bạn**.
- **VietMap:** the link **Đăng ký khoá VietMap** opens the registration at VietMap. Your administrator enters the [key](installation-guide.md#vietmap-key) on the server. Without it, the page searches only your own data.

## Find a place

1. Type a name, an address, or a part of it into the field **Tên hoặc địa chỉ**. Suggestions appear while you type.
2. Choose a suggestion with the mouse or with the arrow keys and Enter. To see all results, press Enter or **Tìm**.
3. Choose a result in the list. Its details appear beside it, on a phone over it.

![Suggestions while you type](images/page-suggestions.png)

You do not have to type exactly:

| You can type | And find |
|---|---|
| Without accents: `nha thuoc` | Nhà Thuốc |
| Only the beginning: `nha th` | Nhà Thuốc, Nhà Thờ |
| Words joined together: `nhathuoc` | Nhà Thuốc |
| With a small mistake: `phuogn` | Phường |
| Short forms: `q5`, `tphcm` | Quận 5, Thành phố Hồ Chí Minh |
| An old or a new address | The same place, before and after the merger of July 2025 |

### Read a result

![Results and the details of one of your own places](images/page-results.png)

The colour of a card shows where a result comes from: **green** is a place of your own data (**Dữ liệu riêng**), **blue** is a place of VietMap. The words that match are highlighted.

In the details you can:

- copy the address, the coordinates or the id of VietMap with **Sao chép**
- compare the units before and after the merger with **Hiện cả địa chỉ mới và cũ**
- see the other columns of your file, such as phone or opening hours, under **Cột khác trong file**
- change your own place with **Sửa**, or delete it with **Xoá**

VietMap sends no coordinates with its search results, so the page cannot show them for these places.

### Narrow the results

The row above the results shows the current choices. Every choice works at once. On a phone, all but the source are behind the button **Lọc**.

| Shows at first | What you choose |
|---|---|
| **Tất cả** | Both sources, only your data, or only VietMap |
| **Cả nước** | One province or city. Type a part of its name, or its initials such as `hcm` |
| **Gần vị trí** | A position, so that places near it come first: **Dùng vị trí của tôi**, or latitude and longitude |
| **Khớp nhất trước** | Whether your data or VietMap comes first |
| **Địa chỉ gốc** | Addresses as they were before or after the merger, or both |
| **20 kết quả** | How many results are listed |

**Bỏ lọc** takes back the source, the province and the position. Without a VietMap key there is only one source, so its choice is not shown.

### On a phone

The page works in Safari on iPhone and iPad and in Chrome on Android. Open the address of the server in your network, for example `http://192.168.1.20:8080`. `localhost` does not work there, because it means the phone itself.

![Results, filters and details on a phone](images/page-phone.png)

To open the page like an app, add it to the home screen:

| Phone | Do this |
|---|---|
| iPhone, iPad | In Safari, press **Share**, then **Add to Home Screen** |
| Android | In Chrome, open the menu (three dots), then **Add to Home screen** |

> [!NOTE]
> **Dùng vị trí của tôi** only works when the address starts with `https://`. This is a rule of the browsers. You can always type the latitude and longitude.

## Manage your data

The area **Dữ liệu** shows how many places there are, when they last changed and where changes are kept.

![The area Dữ liệu](images/page-data.png)

### Load a file

GeoSearch reads `.xlsx`, `.csv` and `.json` files. Each row is one place and needs an id (`Id`), a name (`Name`) and a position (`Point`, latitude and longitude as `10.757,106.676`). An address (`Address`) is recommended. **Tải file mẫu** gives you a file to start from, and the chapter [Your data](data-guide.md) explains every column.

1. Choose what the file is for:

   | Choice | Effect |
   |---|---|
   | **Thêm và cập nhật** | Adds new places. A place with the same `Id` is replaced by the row of the file |
   | **Thay toàn bộ** | Deletes the places that were loaded or added before, and keeps the rows of the file |

2. Drag the file onto the page, or press **Chọn file**. It is loaded at once. Only **Thay toàn bộ** asks first: press **Xoá và thay bằng file này**.
3. Read the summary. It says how many places were added and replaced. **Tìm thử** takes you to the search.

![A file was loaded, two rows were skipped](images/page-file-loaded.png)

Rows that cannot be used are skipped, the others are loaded. Under **dòng bị bỏ qua** you see the number of each row and the reason. Correct these rows in your file and load it again with **Thêm và cập nhật**.

> [!WARNING]
> **Thay toàn bộ** cannot be undone on the page. Keep the file you loaded before, or ask your administrator for a backup.

### While a file is sent

A large file takes a while. You can go on searching meanwhile.

<!-- cols: 34 66 -->

| When | What happens |
|---|---|
| You close the page, and its address starts with `https://` or `http://localhost` | The browser sends the rest, for up to about five minutes. Keep the browser itself open. The page shows the result when you open it again |
| You close the page at another `http://` address | The file may not arrive. Keep the page open until the summary appears |
| The connection is lost, or the server restarts | The page sends the file again by itself, for about 40 seconds |
| The page says that loading was interrupted (**bị ngắt giữa chừng**) | Load the file again. No place is added twice |

### Add, change and delete one place

| To | Do this |
|---|---|
| Add a place | In **Dữ liệu** press **Thêm một địa điểm**. Fill in the form and press **Thêm địa điểm**. **Thêm cột khác** adds a column of your own |
| Change a place | Find it in **Tìm kiếm**, press **Sửa**, then **Lưu thay đổi**. The id cannot be changed |
| Delete a place | Find it, press **Xoá**, then confirm with **Xoá địa điểm**. **Giữ lại** keeps it |
| Delete all places | In **Dữ liệu** press **Xoá hết dữ liệu**, then confirm with **Xoá hết**. Without other places, searches then use VietMap only |

The next search already shows the change.

### Read the files on the server again

Your administrator can put files into a folder of the server or connect a database. After a change there, press **Đọc lại dữ liệu**. Nothing has to be restarted. Places that come from such a file can only be deleted in that file: **Thay toàn bộ** and **Xoá hết dữ liệu** keep them. A change that you make with **Sửa** is kept on the server and counts instead of the file.

### The admin key

If your administrator has set an admin key, the page asks for it (**Khoá quản trị**) at the first change. The page remembers it until you close or reload it, and does not store it on your computer. Searching never needs a key.

## For developers

The area **Tích hợp** has three tabs. The chapter [Integration](integration-guide.md) continues from there.

- **Gọi API** shows the request of the current search for cURL, JavaScript, Swift and Kotlin, the answer as JSON, and the addresses of the API.
- **Chấm điểm** explains the score of each result. Move a weight to see how the order changes. This affects only what you see; the administrator sets the weights for everyone, see the chapter [Settings](configuration-reference.md).
- **Prompt cho AI** copies a text for an AI coding assistant that integrates GeoSearch into your application.

![The tab Chấm điểm](images/page-scoring.png)

## If something does not work

When you report a problem, send the whole message and the text under **Chi tiết kỹ thuật**. After an error of the server, the message has a number (**Mã để báo người quản trị**) with which the administrator finds the request in the log. Never send the admin key.

| What you see | What to do |
|---|---|
| No results | Check the filters, then press **Bỏ lọc và tìm lại**. Try fewer words |
| Your own places are missing | Look at the number of places in **Dữ liệu**. Load your file, or press **Đọc lại dữ liệu** |
| Results of VietMap are missing | The page says why. Your own places are still found. Tell your administrator if it lasts |
| A file is refused | The message names the reason, such as a missing column or a wrong type of file. Compare with **Tải file mẫu** |
| Accents of a `.csv` file are wrong | Save it in Excel as "CSV UTF-8", or load the `.xlsx` file |
| The key is refused | Check for missing characters, or ask your administrator |
| The page does not open on a phone | See [On a phone](#on-a-phone). Phone and server must be in the same network, and the administrator has to [allow it](deployment-guide.md#phones-and-other-computers) |
| The page cannot reach the server | Wait a moment and press **Thử lại**. If it lasts, tell your administrator |
