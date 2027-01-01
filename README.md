# KaiMem

Sổ giấy để viết, điện thoại để nhắc.

KaiMem là app Android cho người hay quên việc và hay trì hoãn. Bạn vẫn viết việc cần làm vào sổ giấy như bình thường. Bạn chụp trang sổ, app đọc chữ viết tay, rồi đưa ra **từng việc một, đúng lúc**, kèm một bước đầu làm được trong 2 phút.

![Các màn hình chính](docs/screens.png)

## Cách dùng hằng ngày

1. **Viết vào sổ.** Quy ước duy nhất: vẽ một ô vuông ☐ ở đầu mỗi dòng ghi việc cần làm.
2. **Chụp trang sổ.** App đọc các dòng có ô vuông, nhận ngày giờ trong câu, và cho bạn xem lại trước khi lưu. Dòng nào không ghi giờ thì app gợi ý một giờ nhắc hợp với nội dung; bấm "Đặt nhắc" nếu bạn muốn. Ghi nhanh cũng được gợi ý giờ. Gợi ý bạn chưa đặt vẫn nằm trên việc cho tới khi bạn đặt hoặc bỏ.
3. **Làm từng việc.** Màn hình chính chỉ có một việc. Bấm "Chỉ làm 5 phút" để bắt đầu, "Để sau" để hẹn lại.
4. **Tối chụp lại trang.** App nhận các ô bạn đã tick. Việc còn lại: mai làm, chia nhỏ, hoặc không làm nữa.
5. **Sáng hôm sau** app gợi ý ba việc để bạn chép tay vào trang mới.

Bước buổi sáng và buổi tối mở từ thông báo, từ màn hình chính vào đúng giờ đó, hoặc bất cứ lúc nào từ "Tất cả việc".

App chỉ gửi thông báo cho việc có giờ. Việc chỉ có ngày thì hiện trên màn hình chính trong ngày đó.

Khi một việc bị để sau đến lần thứ ba, app hỏi có gì đang vướng (việc to quá, chưa rõ, thấy ngại) rồi đề xuất cách viết lại việc đó kèm một bước đầu nhỏ hơn.

Không có chuỗi ngày, không có điểm, không có lời trách.

## Cần có

- Android 8.0 trở lên, máy 64-bit.
- **Một cách để app dùng Claude.** Dán vào Cài đặt một lần; dán loại nào app tự nhận loại đó:
  - **Token Claude Code** (bắt đầu bằng `sk-ant-oat`): dùng gói Claude bạn đang trả, tính vào giới hạn của gói, không tốn thêm tiền. Trên máy tính chạy `claude setup-token`, đăng nhập rồi chép token. App tải Claude Code chính thức của Anthropic về điện thoại (khoảng 165 MB, cài xong gần 350 MB) và chạy nó ngay trên máy. Cần Android 11 trở lên.
  - **Khóa API** (bắt đầu bằng `sk-ant-api`): tạo tại platform.claude.com. Anthropic tính phí theo lượng dùng, trừ vào tiền bạn nạp trong tài khoản đó.

Chưa kết nối thì vẫn ghi nhanh được, nhưng app không đọc được trang sổ và không nhận ngày giờ trong câu; muốn được nhắc, bạn tự đặt ngày giờ cho từng việc.

Cách dùng token là cho **chính bạn, trên máy của bạn**: app chỉ chạy lệnh `claude` chính thức với token của bạn, như một script cá nhân. Anthropic không cho phép app của bên thứ ba dùng gói thuê bao của người khác, nên đừng phát hành app này cho người khác dùng theo cách đó.

## Dữ liệu của bạn

- Danh sách việc lưu trên máy. Nếu máy bật sao lưu Android, danh sách việc có trong bản sao lưu của bạn; token, khóa API và Claude Code thì không.
- Ảnh trang sổ chỉ dùng để đọc: app không giữ lại ảnh sau khi bạn lưu.
- Gửi tới Claude (dịch vụ AI của Anthropic): ảnh trang sổ, nội dung ghi nhanh, và tên các việc đang có trong app (để đối chiếu với trang vừa chụp, hoặc để gợi ý bước đầu khi một việc bị vướng). Nhập bằng giọng nói đi qua dịch vụ nhận giọng nói của điện thoại.
- App dùng model `claude-opus-5-6`. Với khóa API, model này chỉ chạy với tài khoản cho phép Anthropic lưu dữ liệu 30 ngày, nên nội dung bạn gửi có thể được Anthropic giữ trong thời gian đó; nếu model từ chối một yêu cầu, Anthropic có thể chạy yêu cầu đó trên một model Claude khác. Với token, nội dung được giữ theo cài đặt của tài khoản Claude của bạn.
- Token và khóa API được mã hóa bằng Android Keystore và không rời khỏi máy. Token chỉ được đưa cho lệnh `claude` chạy trên máy; app không tự gửi token đi đâu. Claude Code chạy không có công cụ nào: nó chỉ đọc ảnh, đọc chữ và trả lời.

## Build

Cần JDK 17 trở lên và Android SDK (platform 36).

```
./gradlew :core:test              # kiểm thử phần logic, không cần Android SDK
./gradlew :app:testDebugUnitTest  # vẽ từng màn hình ra ảnh trong app/build/screens
./gradlew :app:assembleDebug      # tạo app/build/outputs/apk/debug/app-debug.apk
```

Bản debug ký bằng `debug.keystore` có sẵn trong repo, để bản build từ máy nào cũng cài đè được lên nhau. Khóa này chỉ dùng cho bản thử, không dùng để phát hành.

## Cấu trúc

- `core/`: Kotlin thuần, không phụ thuộc Android. Mô hình dữ liệu, lưu file, chọn việc "bây giờ", hẹn lại, nhắc việc, gộp kết quả chụp trang, hỏi Claude qua Claude API hoặc qua Claude Code.
- `app/`: giao diện Jetpack Compose, thông báo, widget.

## Thành phần đi kèm

Để chạy được Claude Code trên Android, APK mang theo các file dưới đây. Chúng là bản gốc, không sửa, chỉ đổi tên cho hợp với Android:

| Thành phần | Giấy phép | Mã nguồn |
| --- | --- | --- |
| proot 5.1.107 (bản của Termux) | GPL-2.0 | [termux/proot](https://github.com/termux/proot), cách dựng ở [termux-packages](https://github.com/termux/termux-packages/tree/master/packages/proot) |
| talloc 2.6.0 | LGPL-3.0 | [talloc.samba.org](https://talloc.samba.org), cách dựng ở [termux-packages](https://github.com/termux/termux-packages/tree/master/packages/libtalloc) |
| libandroid-shmem | BSD-3-Clause | [termux/libandroid-shmem](https://github.com/termux/libandroid-shmem) |
| Alpine Linux minirootfs 3.25.1 | nhiều giấy phép, có GPL-2.0 | [aports](https://gitlab.alpinelinux.org/alpine/aports) |
| Be Vietnam Pro | OFL-1.1 | xem `app/BeVietnamPro-OFL.txt` |

Claude Code không nằm trong repo hay APK. App tải thẳng từ npm của Anthropic khi bạn bấm tải, và đối chiếu với mã băm npm công bố trước khi dùng.
