# TextEdit – app Android sửa file văn bản

Mỗi lần push lên `main`, GitHub Actions tự build APK, tạo tag `v1.0.N` và Release có sẵn file APK (tab **Releases**).
Bản mới **cài đè** được lên bản đang dùng (giữ nguyên thẻ, bản nháp và cài đặt), xem mục [Cập nhật](#cập-nhật-và-cài-đè).

## Soạn thảo
- **Nhiều thẻ (tab)**: mở nhiều file cùng lúc (chọn nhiều file một lượt), chuyển thẻ bằng cách chạm; thẻ có dấu `*` khi chưa lưu. Tạo thẻ mới nằm trong menu 📁 trên thanh tiêu đề (thanh thẻ không có nút `+`).
- **Hoàn tác / Làm lại không giới hạn**: lịch sử lưu theo từng thay đổi (chỉ phần chữ bị đổi), nên không giới hạn số bước và không tốn RAM theo cỡ file. Các lần gõ liên tiếp được gộp thành một bước.
- **Tìm / Thay thế**: tìm tiếp / lùi, phân biệt hoa thường, biểu thức chính quy (Regex), thay một chỗ, thay tất cả (hỗ trợ `$1` khi bật Regex). **Nhảy tới dòng** (`dòng` hoặc `dòng:cột`).
- **Bảng mã**: tự nhận diện BOM, UTF-8, UTF-16, ISO-2022-JP, Shift_JIS, EUC-JP, GBK/GB18030, Big5, EUC-KR, Windows-125x… (tối đa 46 bảng mã tùy máy). Chạm vào tên bảng mã ở thanh trạng thái để **mở lại với bảng mã khác**, **lưu với bảng mã khác** hoặc bật/tắt BOM.
- **File lớn**: giải mã ở luồng nền, tô màu chỉ trong vùng đang nhìn thấy, số dòng tính lười. Giới hạn mở file: 12 MB.
  Từ **150KB** trở lên app tự bật *chế độ tệp lớn*: tắt gợi ý/chính tả của bàn phím và không dùng lớp vẽ phần cứng; việc này làm lặng lẽ (không hiện thông báo) và **giữ nguyên cài đặt “Cắt dòng” của bạn**. Văn bản trên 80.000 ký tự không bao giờ bị nhét vào `Bundle` của hệ thống (tránh `TransactionTooLargeException` khi bấm Home hoặc xoay màn hình); bản nháp được lưu bằng cơ chế phiên riêng của app.
- Thanh trạng thái: dòng/cột, ngôn ngữ cú pháp (chạm để đổi), bảng mã.

## Lập trình
- **Tô màu cú pháp**: 126 ngôn ngữ / định dạng, nhận theo đuôi hoặc tên file (có thể chọn thủ công). Bộ tô màu tự viết, chạy ở luồng nền, không dùng thư viện ngoài.
- **Tự thụt lề** dòng mới (thêm một cấp sau `{ ( [`, và sau `:` với Python/YAML…), **Thụt vào / Thụt ra** cho các dòng đang chọn (nút trên thanh công cụ, menu nhấn giữ, hoặc phím Tab / Shift+Tab). Độ rộng thụt lề chỉnh được (2–8).
- **Xem trước**: HTML, SVG, CSS, Markdown, AsciiDoc (bộ hiển thị Markdown/AsciiDoc tự viết, hỗ trợ phần cú pháp thông dụng, không phải toàn bộ đặc tả).
- **Chọn màu Hex**: chèn mã `#RRGGBB`; nếu con trỏ đang nằm trên một mã màu thì mở đúng màu đó và thay thế. Dưới ô Hex có **8 ô màu nhanh** (đỏ, cam, vàng, lục, lam nhạt, xanh dương, tím, trắng): chạm một ô là nhảy tới màu đó rồi tinh chỉnh tiếp bằng H/S/V.
- **Chạy online**: 38 ngôn ngữ ánh xạ sang Judge0 (mặc định `https://ce.judge0.com`, đổi được trong Cài đặt, có thể nhập token). Mã nguồn được gửi lên máy chủ đó, nên app hỏi đồng ý trước lần đầu. JavaScript chạy ngay trong app, HTML/CSS/Markdown/AsciiDoc thì xem trước.

## Kết nối
- **Google Drive / Dropbox / OneDrive**: qua trình chọn file của Android (hệ thống tài liệu SAF). Cần cài app đám mây tương ứng trên máy; app không tự đăng nhập đám mây.
- **FTP / FTPS / SFTP**: nhập máy chủ, cổng, tài khoản, mật khẩu; duyệt thư mục, mở và lưu file. SFTP ghi nhớ dấu vân tay khóa máy chủ ở lần kết nối đầu tiên.
- **GitHub / GitLab**: dùng token cá nhân (Personal Access Token), duyệt kho, mở file và lưu thành commit (có hỏi nội dung commit). Mật khẩu và token chỉ được lưu trên máy khi bạn tích “Nhớ trên thiết bị này” (lưu dạng thường trong bộ nhớ riêng của app).
- **File hệ thống (root)**: dùng `su`; chỉ hoạt động trên máy đã root.

## Giao diện
- **Sáng / Tối / Theo hệ thống (Mobile)**, phông chữ (có sẵn hoặc file .ttf/.otf), cỡ chữ, màu chữ, hình nền (màu / ảnh / video từ file hoặc liên kết), cắt dòng, số dòng, thanh công cụ mini, ngôn ngữ giao diện (12 ngôn ngữ, xem mục [Ngôn ngữ giao diện](#ngôn-ngữ-giao-diện)).
- **Cuộn hai chiều có khóa trục**: khi tắt “Cắt dòng”, vuốt cả dọc lẫn ngang. Vuốt gần như thẳng đứng thì chỉ trượt dọc (không lắc ngang), vuốt gần như nằm ngang thì chỉ trượt ngang, vuốt chéo thì trượt tự do; đà trượt khi thả tay cũng theo đúng trục đã khóa.
- **Chỉ báo cuộn ngang**: vạch xanh #0099CC dày 3dp sát đáy vùng code cho biết đang cuộn ngang tới đâu (luôn hiện khi nội dung đã cuộn sang phải; ở mép trái chỉ chớp 1,4 giây sau lần cuộn rồi mờ dần; chế độ “Cắt dòng” không có gì để cuộn ngang nên không vẽ).
- **Phím tắt (bàn phím ngoài)**: `Ctrl+S` lưu, `Ctrl+Shift+S` lưu thành, `Ctrl+O` mở, `Ctrl+N` thẻ mới, `Ctrl+W` đóng thẻ, `Ctrl+F` tìm, `Ctrl+H` thay thế, `Ctrl+G` tới dòng, `Ctrl+Z` hoàn tác, `Ctrl+Y` / `Ctrl+Shift+Z` làm lại, `Ctrl+Tab` / `Ctrl+PageDown` thẻ kế, `Ctrl+PageUp` thẻ trước, `F3` / `Shift+F3` tìm tiếp / lùi, `Tab` / `Shift+Tab` thụt lề, `Esc` đóng khung tìm.
- **Nhấn giữ** trong văn bản: menu mini (Dán, Chọn tất cả; Sao chép/Cắt khi đang chọn; Thụt vào/ra khi dòng có chữ).

## Bố cục (kiểu trình soạn thảo di động gọn)
Màn hình chỉ có: thanh trên ➔ thanh thẻ ➔ vùng soạn thảo ➔ **Mini Bar**.
- **Mini Bar** (cao 40dp, nền #252526 ở giao diện tối / #ECEFF1 ở giao diện sáng, đổ bóng nhẹ, luôn nổi trên bàn phím ảo): đầu thanh là **11 nút icon xanh ngọc** giống QuickEdit gốc (Mở, Dán, Chép, Lùi, Tiến, Tìm, ← Trái, Lưu, → Phải, Chạy, ✕ Đóng), rồi Tab / Lùi Tab nối liền 32 ký hiệu chia 4 cụm, cuối thanh là nút **⊕**:
  `( ) { } [ ]` │ `" ' = : ; . ,` │ `+ - * / < > ! & |` │ `_ \ ? # $ @ % ^ ~ `` ` ``.
  **Tùy chỉnh được**: giữ lâu bất kỳ nút nào để đổi chữ / emoji, gắn một ảnh bất kỳ (PNG, JPG, WebP…) làm icon (ảnh được thu nhỏ tối đa 128px rồi lưu dạng PNG trong bộ nhớ riêng của app), đặt đoạn code mẫu sẽ được chèn khi chạm (`$0` là vị trí con trỏ, các dòng sau tự thụt bằng dòng đang gõ) hoặc xóa nút. Nút ⊕ thêm nút ký hiệu / đoạn code mẫu, nút hành động (Mở, Tab, Lùi Tab, Dán, Sao chép, Hoàn tác, Làm lại, Tìm, Chạy, Lưu, ← Trái, → Phải, ✕ Đóng) hoặc vạch ngăn cụm, và có mục khôi phục bố cục mặc định.
  **Lướt tự do**: đặt tay lên bất kỳ nút nào rồi kéo ngang là thanh đi theo ngay (ngưỡng 5dp, không cần nhấn giữ), thả tay thì trượt tiếp theo quán tính mạnh hơn mặc định 1,35 lần, chạm vào để dừng. Thanh tự xử lý cử chỉ (`FlowScrollView`) và không bao giờ giành focus của khung soạn thảo nên bàn phím ảo không nhấp nháy; thanh thẻ, hàng nút nhanh và thanh đường dẫn của trình duyệt file dùng chung cơ chế này.
  Bố cục mặc định trên chỉ áp dụng khi bạn chưa tự chỉnh Mini Bar; đã chỉnh từ trước thì bấm ⊕ ▸ Khôi phục mặc định để nhận bố cục mới.
  Nếu hệ thống không tự co cửa sổ khi bàn phím mở (Android 11+), app tự đệm thêm đúng phần bị che để Mini Bar không bao giờ nằm dưới bàn phím.
  `Tab` chèn dấu cách hoặc ký tự Tab theo Cài đặt và thụt cả khối nếu đang chọn nhiều dòng. Bấm `{ ( [ " '` khi đang bôi đen sẽ bọc đoạn đó thay vì xóa; không bôi đen thì tự đóng cặp, bấm ký tự đóng thì nhảy qua.
- **Hàng nút thao tác nhanh** (bật ở Cài đặt > Hiển thị, mặc định tắt): 11 nút Mở, Dán, Chép, Lùi, Tiến, Tìm, ← Trái, Lưu, → Phải, Chạy, ✕ Đóng; mỗi nút là icon vector phía trên và nhãn ngắn phía dưới, chia đều chiều ngang và lướt ngang tự do khi màn hình hẹp nên chữ “Chạy” không bị cắt. ← / → dịch con trỏ một ký tự (đang bôi đen thì thu vùng chọn về đầu / cuối như phím mũi tên); ✕ đóng thẻ hiện tại và hỏi nếu chưa lưu.
- **Nút bút chì ✏️** trên thanh trên (giữa 📁 và ⋮): chạm để chuyển nhanh giữa soạn thảo và chỉ đọc; đang chỉ đọc thì đổi thành **ổ khóa vàng** và bàn phím ảo không bật lên. Trạng thái này không còn chiếm chỗ trong tên file trên thanh tiêu đề.
- **Thanh trạng thái** mặc định ẩn; bảng mã, cú pháp, thống kê (dòng, từ, ký tự, kích thước, vị trí) nằm trong menu ⋮. Bật lại ở Cài đặt > Hiển thị.
- **Menu ⋮** (rộng cố định 240dp, chữ cách ô chọn 12dp), 14 mục chia 4 nhóm: Tìm kiếm & Thay thế · Biên dịch / Chạy thử · Nhảy tới dòng… │ Tự động xuống dòng ☑ · Chế độ chỉ đọc ☐ │ Ngôn ngữ cú pháp (Lua) · Bảng mã (UTF-8) │ Chèn mã màu · Chèn ngày giờ · Thống kê tệp · Chia sẻ.
- **Trình duyệt file riêng** (thanh đường dẫn, thư mục màu cam, chọn nhiều file bằng nhấn giữ, ô nhập tên khi lưu): cần cấp quyền truy cập bộ nhớ lần đầu. Thanh trên có 📁+ (thư mục mới), ⇅ (sắp xếp theo tên / thời gian sửa / kích thước / loại) và ⋮ (hiện tập tin ẩn, chỉ hiện tệp văn bản/mã nguồn, chuyển sang bộ chọn hệ thống SAF dùng cho Drive, Dropbox, OneDrive). Dưới tiêu đề có 3 nút chuyển nhanh **⭐ Workspace │ 📱 Bộ nhớ máy │ ☁ Đám mây / Git** (nút thứ ba đóng trình duyệt và mở menu đám mây / Git).
- **Lưu thành** mở thẳng hộp thoại duyệt thư mục (không còn bảng chọn 4 dòng): thanh đường dẫn chạm được kèm nút 🏠 (về bộ nhớ gốc), dòng “Tên tập tin: [tên] . [đuôi]” tách hai ô riêng (đuôi gợi ý theo ngôn ngữ của thẻ: Lua → `lua`, Python → `py`…; gõ luôn cả đuôi vào ô tên như `Door.lua` mà không đụng tới ô đuôi thì lấy đúng tên đó, không thành `Door.lua.txt`), hàng `← ..` lùi ra thư mục cha, danh sách thư mục kèm ngày sửa, nút HỦY BỎ / LƯU LẠI. Máy chủ FTP/SFTP, Git, Drive / Dropbox / OneDrive (bộ chọn hệ thống) và file hệ thống (khi đã bật root) nằm ở tab ☁ Đám mây / Git.
- **Ngăn kéo bên trái** (Gần đây, Workspace, Bộ nhớ máy…): bấm ☰ hoặc đặt ngón tay ở mép trái màn hình (dải 40dp, trùng cột số dòng) rồi vuốt sang phải, ngăn kéo trượt theo ngón tay. Android 10 trở lên dành mép trái cho cử chỉ “Quay lại” nên app xin hệ thống nhường dải này (Android chỉ cho tối đa 200dp chiều cao, app đặt giữa màn hình).
- **Lọc tệp thông minh** (mục “Chỉ hiện tệp văn bản/mã nguồn” trong menu ⋮ của trình duyệt, mặc định bật; tắt đi là thấy mọi tệp): ẩn thư mục rác của hệ thống / ứng dụng khác (`Android`, `DCIM`, `Zalo`, `Canva`, `com_...`...), ảnh / nhạc / video / APK / tệp nén; giữ tệp có đuôi văn bản hoặc mã nguồn (`.lua .txt .json .xml .html .js .py .java .kt .md .log`... và mọi đuôi bộ tô màu nhận ra), còn tệp không có đuôi thì đọc 256 byte đầu, có byte NUL là nhị phân và bị ẩn. Tệp / thư mục bắt đầu bằng dấu chấm thì do mục “Hiện tập tin ẩn” riêng quyết định (mặc định ẩn).
- **Workspace**: thư mục `Documents/TextEditWorkspace` tự tạo khi cần và là nơi lưu mặc định của thẻ “Chưa đặt tên”. Bản nháp chưa lưu còn được chép sang `TextEditWorkspace/.drafts` (ghi ở luồng nền, tắt được ở Cài đặt > Tệp và hệ thống) nên **không mất khi gỡ app cài lại hoặc xóa dữ liệu app**; lần mở sau, nếu bộ nhớ riêng của app không còn phiên nào thì các bản nháp được khôi phục thành thẻ chưa lưu. Phiên làm việc cũng được ghi 1,5 giây sau khi ngừng gõ và ngay khi app rời màn hình, nên bị hệ thống tắt khi chuyển sang game vẫn mở lại đúng thẻ, chữ và vị trí con trỏ.
- **Thanh thẻ** cao 38dp: thẻ đang mở có chữ sáng và vạch xanh ngọc #009688 dày 3dp ở đáy, thẻ còn lại chữ xám mờ; thẻ chưa lưu có dấu `*` trước tên.
- **Vùng soạn thảo**: dòng đang đặt con trỏ (cả dòng, kể cả khi “Cắt dòng” chia nó thành nhiều hàng) là một khung bo góc 6dp, nền mờ (#16FFFFFF ở nền tối, #16000000 ở nền sáng), viền 1,2dp và vạch nhấn 3,5dp sát cột số dòng (xanh lơ #00E5FF ở nền tối, xanh ngọc #009688 ở nền sáng; vẽ dưới chữ nên không che code; tắt bằng “Tô sáng dòng hiện tại”), thanh cuộn nhanh màu xanh ngọc, cột số dòng đứng yên khi cuộn ngang. Khoảng đệm cột số dòng: 10dp lề trái │ số dòng │ 8dp │ vạch kẻ │ 10dp │ chữ code. Số dòng hiện tại chỉ đổi màu (#858585 → #CCCCCC), không in đậm nên không lệch hàng. Đệm đáy 80dp (`clipToPadding=false`) để cuộn dòng cuối lên khỏi mép bàn phím, không bị cắt nửa chữ.
- **Bảng màu cú pháp** (tối) chia 4 nhóm như VS Code: điều khiển `if then else end return` tím hồng #C586C0, khai báo `local function not and or` xanh lam #569CD6, hàm / phương thức `GetService pcall loadstring` vàng nhạt #DCDCAA, chuỗi cam đất #CE9178.
- Giao diện Sáng, Tối (nền #1E1E1E) hoặc Đen tuyền; thanh trên #2B3A42, màu nhấn xanh ngọc #009688. Cài đặt có nút ← quay lại, vạch kẻ giữa các dòng và chia 3 nhóm theo quy tắc *mắt / tay / lưu trữ*: **Hiển thị** (giao diện, phông chữ & cỡ chữ gộp một dòng, số dòng, tô màu cú pháp, tô sáng dòng hiện tại, Mini Bar, thanh trạng thái, hàng nút nhanh, toàn màn hình, hình nền), **Soạn thảo** (tự xuống dòng, tự thụt đầu dòng, tự đóng cặp ngoặc, độ rộng thụt lề, dùng dấu cách thay Tab, hiện khoảng trắng ẩn, gợi ý bàn phím), **Tệp và hệ thống** (khôi phục phiên, tự lưu, .bak, bảng mã & kiểu xuống dòng, root, máy chủ Judge0, kiểm tra cập nhật). Mỗi mục có dòng mô tả nhỏ, công tắc ở lề phải; dòng “độ đậm nền sau chữ” chỉ hiện khi đã chọn ảnh/video nền và là một **thanh trượt nằm ngay trong dòng** (kéo là đổi, phần trăm nhảy theo); cỡ chữ mặc định 14, giãn dòng 1,2.
- **Mặc định**: giao diện Tối; số dòng, tô màu cú pháp, tô sáng dòng hiện tại, Mini Bar, tự thụt đầu dòng, tự đóng cặp, dùng dấu cách thay Tab (rộng 4), khôi phục phiên bật; tự xuống dòng, thanh trạng thái, hàng nút nhanh, toàn màn hình, hiện khoảng trắng, gợi ý bàn phím, tự lưu, file .bak, root đều tắt.
- **Ảnh/video nền**: nền bên ngoài được làm mờ và phủ lớp tối/sáng nhẹ; vùng chữ có nền đặc hơn nên dễ đọc và **không còn viền khung dày** ở bốn cạnh. Cột số dòng có vạch chia, giữa các thẻ cũng có vạch chia.

## Cập nhật và cài đè
- **Trong app**: Cài đặt > Tệp và hệ thống > *Kiểm tra cập nhật*. App hỏi GitHub bản phát hành mới nhất; nếu có bản mới thì tải APK rồi nhờ hệ thống cài **đè** lên bản đang dùng (thẻ, bản nháp, cài đặt được giữ nguyên). Lần đầu Android sẽ yêu cầu cho phép app này “cài ứng dụng không rõ nguồn”. Cần kho công khai (API không đăng nhập).
- **Điều kiện để cài đè được**: cùng chữ ký và `versionCode` lớn hơn. CI đặt `versionCode` = số lần chạy workflow (`-Pvcode`) và ký mọi bản bằng cùng một khoá debug cố định (`app/debug.keystore`). Trước đây mỗi lần CI chạy trên máy mới đều sinh khoá debug ngẫu nhiên nên chữ ký đổi và Android báo “xung đột gói”.
- **Lưu ý**: bản cài *trước* khi có khoá cố định dùng chữ ký ngẫu nhiên khác, nên **lần đầu phải gỡ cài đặt bản cũ một lần** (mất dữ liệu app ở bản cũ), từ các bản sau cài đè bình thường. Khoá debug được đưa công khai vào kho nên ai cũng ký được một bản “cập nhật” cài đè lên app này; chỉ phù hợp cho dự án cá nhân/thử nghiệm. Muốn phát hành thật, hãy tạo khoá riêng và lưu trong GitHub Secrets.

## Hiệu năng
- Cuộn có quán tính (vuốt rồi thả, văn bản trượt tiếp rồi chậm dần; chạm để dừng).
- Chỉ mục dòng cập nhật theo từng thay đổi (không quét lại cả file mỗi phím gõ).
- Tô màu cú pháp chạy ở luồng nền và chỉ gắn/gỡ những phần màu thật sự đổi (cuộn hay gõ chỉ đụng vài chục span).
- Không sao chép cả văn bản khi chuyển thẻ hay lưu phiên nếu chữ chưa đổi; mã hóa khi lưu chạy ở luồng nền.
- Tắt tách từ chất lượng cao, nối từ, phân tích văn bản khi chọn và tự điền của hệ thống trên ô soạn thảo.
- Tô màu cú pháp chờ 120ms sau khi ngừng gõ và 40ms khi đang cuộn; chỉ tô vùng nhìn thấy cộng đệm một màn hình trên/dưới.
- Không dùng kiểu nhập “mật khẩu hiển thị” để tắt dò chính tả, vì nó làm hỏng gõ tiếng Việt (Telex/VNI); app dùng cờ `NO_SUGGESTIONS`.

## Ngôn ngữ giao diện
Danh sách chọn **chỉ liệt kê ngôn ngữ có bản dịch thật** (mỗi ngôn ngữ đủ 300 chuỗi): English (mặc định), Tiếng Việt, 中文（简体）, 日本語, 한국어, Русский, Español, Français, Português, Deutsch, ไทย, Bahasa Indonesia, cùng mục “Theo hệ thống”.
Trước đây danh sách liệt kê mọi mã ISO nhưng chỉ có tiếng Anh và tiếng Việt, nên chọn ngôn ngữ khác (ví dụ `kru`) thì Android không thấy thư mục `values-xx` và rơi về tiếng Anh; mã cũ đã lưu như vậy được tự đưa về “Theo hệ thống”. Mã vùng như `pt-BR`, `zh_CN` được gộp về `pt`, `zh`, còn `id` về mã cũ `in` của Android.
Các bản dịch ngoài tiếng Việt và tiếng Anh do AI viết, nên người bản ngữ nên xem lại. Muốn thêm ngôn ngữ: tạo `app/src/main/res/values-<mã>/strings.xml` đủ chuỗi (sao chép từ `values/strings.xml` rồi dịch, nhớ viết `\'` cho dấu nháy đơn và giữ nguyên `%1$s`, `%d`) và thêm một dòng vào `UiLangs.ALL`.

## Build
- GitHub: push lên `main` hoặc chạy tay workflow **Build APK** ở tab Actions.
- Android Studio: mở thư mục này, **Build > Build APK(s)**.
