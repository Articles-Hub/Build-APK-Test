# Recon: VS Code for the Web (vscode.dev) → app TextEdit (Android)

Ngày lập: 2026-12-01. Nguồn: chỉ tài liệu công khai (xem mục 2). Không đăng nhập, không đọc mã nguồn hay gọi API riêng của vscode.dev. Chưa có ảnh chụp màn hình trong `replica/screens/`: các màn hình dưới đây suy ra từ tài liệu, không phải quan sát trực tiếp.

## 1. Phạm vi (đề xuất, chờ xác nhận)

| Câu hỏi | Chọn |
| --- | --- |
| App và nền tảng gốc | VS Code for the Web, trình duyệt máy tính |
| Lát cắt | Vòng lặp cốt lõi: mở file, soạn nhiều thẻ, tìm/thay, nhảy dòng, Command Palette, lưu. Bỏ extension, terminal, debugger |
| Dùng cho ai | Chính app TextEdit của bạn (repo build APK). Mục tiêu là lấy những gì còn thiếu ở TextEdit, không dựng lại vscode.dev |

Đích đến là điện thoại cảm ứng, nên phím tắt và rê chuột phải đổi thành nút, cử chỉ, menu.

## 2. Nguồn

| Nguồn | Cho ta cái gì |
| --- | --- |
| https://code.visualstudio.com/docs/editor/vscode-web | Việc vscode.dev làm được/không làm được, cách mở file và kho |
| https://code.visualstudio.com/docs/getstarted/userinterface | Các vùng giao diện: Activity Bar, Side Bar, Explorer, Outline, Timeline, tab, Panel, Status Bar, Command Palette |
| https://code.visualstudio.com/docs/editing/codebasics | Soạn thảo: nhiều con trỏ, gập mã, tìm/thay, word wrap, tự lưu, bảng mã |
| https://code.visualstudio.com/docs/getstarted/settings | Giao diện Settings, phạm vi User/Workspace |

Chưa đọc: trang giá, changelog, video hướng dẫn, trang Command Palette riêng (trang đó không mở được qua công cụ). Chưa kiểm tra điều khoản sử dụng của Microsoft; vì chỉ dùng tài liệu công khai nên không cần tài khoản.

## 3. Danh sách màn hình

| ID | Màn hình | Cách vào | Mục đích | Thành phần chính | Trạng thái (theo tài liệu) |
| --- | --- | --- | --- | --- | --- |
| S01 | Chào mừng / Get Started | Mở vscode.dev | Tạo file, mở thư mục, mở kho | Nút Open Folder, Open Remote Repository, danh sách gần đây | Trống |
| S02 | Cửa sổ chính | Sau khi mở | Khung toàn bộ | Activity Bar, Side Bar, vùng soạn thảo, Panel, Status Bar | Trình duyệt không hỗ trợ thư mục (chỉ mở từng file) |
| S03 | Explorer | Activity Bar | Cây file/thư mục | Cây, Open Editors, Outline, Timeline | Trống, đang lọc, chọn nhiều |
| S04 | Vùng soạn thảo + thẻ | Mở file | Soạn thảo | Thẻ, breadcrumbs, minimap, sticky scroll, vạch thụt lề, số dòng | Thẻ xem trước (in nghiêng), thẻ ghim, thẻ có thay đổi chưa lưu |
| S05 | Chia nhóm soạn thảo | Ctrl+\ | Xem hai file cạnh nhau | Nhóm editor, lưới | Dọc, ngang |
| S06 | Find / Replace widget | Ctrl+F, Ctrl+H | Tìm/thay trong file | Ô tìm, Match Case, Whole Word, Regex, Preserve Case, tìm trong vùng chọn | Không thấy kết quả, đang thay |
| S07 | Search view | Ctrl+Shift+F | Tìm nhiều file | Ô tìm, ô thay, cây kết quả | Trống, nhiều kết quả |
| S08 | Command Palette | Ctrl+Shift+P | Gọi mọi lệnh | Ô nhập, danh sách lệnh có phím tắt, tiền tố `?` | Trống, lọc mờ |
| S09 | Quick Open | Ctrl+P | Mở file theo tên | Ô nhập, danh sách file gần đây | Trống, không khớp |
| S10 | Nhảy tới dòng / ký hiệu | Ctrl+G, Ctrl+Shift+O | Điều hướng | Ô nhập số dòng hoặc `@ký hiệu` | Dòng ngoài phạm vi |
| S11 | Source Control | Activity Bar | Xem thay đổi, commit | Danh sách thay đổi, ô commit | Không có thay đổi |
| S12 | Extensions | Activity Bar | Cài tiện ích | Ô tìm, danh sách | Chỉ tiện ích hỗ trợ web |
| S13 | Settings | Ctrl+, | Cài đặt | Ô tìm, nhóm Commonly Used, tab User/Workspace, dấu mục đã đổi, bộ lọc `@` | Có lọc, đã đổi |
| S14 | Thanh trạng thái và menu của nó | Chạm mục ở đáy | Đổi ngôn ngữ, bảng mã, thụt lề, EOL | Chữ có thể bấm | Mở lại/Lưu với bảng mã khác |
| S15 | Trung tâm thông báo | Biểu tượng chuông | Lịch sử thông báo | Danh sách, Không làm phiền | Có lỗi, im lặng |
| S16 | Timeline / Local History | Explorer > Timeline | Khôi phục bản cũ | Danh sách bản chụp, so sánh, khôi phục | Chưa có bản nào |
| S17 | Zen mode | Ctrl+K Z | Ẩn hết giao diện | Chỉ còn editor căn giữa | Thoát bằng Esc hai lần |

## 4. Luồng người dùng

```
F01 Mở và sửa file cục bộ
    S01 -> (chọn file/thư mục) -> S03/S04 -> gõ -> lưu
    edge: trình duyệt chỉ mở được file lẻ, file lớn, bảng mã lạ
    Số bước: 3 chạm tới lúc gõ được

F02 Mở kho GitHub, sửa, commit
    S01 -> Open Remote Repository -> S03 -> S04 -> S11 (commit)
    edge: chưa đăng nhập, xung đột, thay đổi chờ trong bộ nhớ trình duyệt

F03 Gọi lệnh bằng Command Palette
    S04 -> S08 -> gõ tên lệnh -> Enter
    Số bước: 2 chạm/phím

F04 Nhảy tới file khác
    S04 -> S09 -> gõ vài chữ -> Enter
    edge: không khớp, nhiều file cùng tên

F05 Tìm và thay trong file
    S04 -> S06 -> gõ -> Enter (tiếp) -> thay một/tất cả
    edge: regex sai, không có kết quả

F06 Tìm trong nhiều file
    S07 -> gõ -> chọn kết quả -> S04
    edge: kết quả quá nhiều

F07 Đổi cài đặt
    S13 -> tìm -> đổi (áp dụng ngay)

F08 Đổi bảng mã / EOL / thụt lề của file
    S14 -> chọn -> (mở lại hoặc chuyển đổi)

F09 Khôi phục bản cũ của file
    S03 -> S16 -> chọn bản -> khôi phục
```

## 5. Thành phần giao diện

| Thành phần | Biến thể | Trạng thái | Dùng ở |
| --- | --- | --- | --- |
| Thẻ (tab) | thường, xem trước, ghim | chọn, có thay đổi, kéo | S04 |
| Ô nhập nhanh (quick input) | lệnh, file, dòng, ký hiệu | trống, lọc, không khớp | S08, S09, S10 |
| Find widget | tìm, tìm + thay | có kết quả n/m, không khớp | S06 |
| Cây (tree) | file, kết quả tìm, Outline | mở, gập, chọn nhiều, lọc | S03, S07 |
| Hộp thoại/lớp phủ giữa | Settings, Extensions | mở, đóng bằng Esc | S12, S13 |
| Thanh trạng thái | các mục chạm được | thường, có cảnh báo | S14 |
| Thông báo | thông tin, cảnh báo, lỗi | Không làm phiền | S15 |
| Vạch/gutter | số dòng, gập mã, điểm dừng, vạch thụt lề | | S04 |
| Công tắc/ô chọn cài đặt | bật tắt, số, danh sách | mặc định, đã đổi | S13 |

## 6. Mô hình dữ liệu suy ra

```
Workspace     id, roots[], recentFiles[], settingsScope
              evidence: S01, S03, S13 | confidence: high
EditorGroup   id, tabs[], activeTab, layoutPosition
              evidence: S05 | confidence: high
Tab           id, fileRef, isPreview, isPinned, isDirty, viewState(cursor, scroll, folds)
              evidence: S04 | confidence: high
TextModel     uri, languageId, encoding, eol, indentation(spaces|tab, size), versionId, undoStack
              evidence: S14, codebasics | confidence: medium
Setting       key, value, scope(user|workspace), modified:boolean
              evidence: S13 | confidence: high
Command       id, title, keybinding, when
              evidence: S08 | confidence: medium
Snippet       prefix, body, languageId   (suy đoán)  | confidence: low
LocalHistoryEntry fileRef, timestamp, content/delta, source(local|git)
              evidence: S16 | confidence: medium
RemoteRepo    provider(github|azure), org, repo, branch, pendingChanges (lưu ở bộ nhớ trình duyệt)
              evidence: vscode-web docs | confidence: high
```

Các trường đánh dấu "suy đoán" hoặc `low` chưa có bằng chứng trực tiếp.

## 7. Ma trận tính năng

Xem `replica/features.csv`. Cột `clone` ở đây không bắt đầu bằng `no` mà ghi trạng thái thật của TextEdit hiện tại (v1.0.13), vì mục đích là tìm chỗ thiếu: 81 dòng, 28 `yes`, 9 `partial`, 44 `no`.

## 8. Không thể/không nên sao chép

| Mục | Lý do |
| --- | --- |
| Marketplace tiện ích, mã tiện ích | Hệ sinh thái và dịch vụ của Microsoft; chạy mã tải về từ bên ngoài không phù hợp ở app này |
| Remote Tunnels, Continue Working On, Settings Sync | Phụ thuộc hạ tầng và tài khoản Microsoft/GitHub |
| Terminal và debugger | vscode.dev gốc cũng không có |
| Logo, biểu tượng, phông Codicon, tên "VS Code" | Tài sản có bản quyền/nhãn hiệu; dùng bộ biểu tượng mở và tên riêng |
| Giao diện giống hệt (bố cục, màu thương hiệu) | Tránh bắt chước trade dress; giữ mẫu tương tác phổ biến |

## 9. Quy mô

- Màn hình: 17 (có thể hợp lại còn khoảng 8 trên điện thoại). Luồng: 9. Thực thể: 9.
- Phần khó: (1) gập mã và vạch thụt lề trên `EditText` mà không giật; (2) nhiều con trỏ trên cảm ứng (EditText chỉ có một vùng chọn nên phải tự dựng lớp chọn); (3) tìm trong nhiều file trên bộ nhớ ngoài và SFTP/GitHub.
- Cỡ ước lượng cho các hạng mục `must`/`should` còn thiếu: **M** (vài tuần), không tính nhiều con trỏ và gập mã. Nếu làm cả hai thì **L**.

## 10. Đề xuất thứ tự (cho bước replica-architect)

1. Nhóm `must` còn thiếu: di chuyển/nhân đôi/xóa dòng, chú thích dòng (nút ở Mini Bar hoặc thanh công cụ).
2. Command Palette + Quick Open (một ô nhập dùng chung, thay cho menu dài).
3. Chọn lần xuất hiện kế tiếp, thay thế không phân biệt hoa thường, tìm trong vùng chọn, Preserve Case.
4. Indent guides, tự nhận thụt lề, chuyển Tab ↔ dấu cách.
5. Local History (mỗi lần lưu giữ một bản), tìm trong nhiều file.
6. Gập mã, nhiều con trỏ (làm sau cùng, rủi ro cao).
