# KaiMem

Sổ giấy để viết, điện thoại để nhắc.

KaiMem là app Android cho người hay quên việc và hay trì hoãn. Bạn vẫn viết việc cần làm vào sổ giấy như bình thường. App chụp trang sổ, đọc chữ viết tay, rồi đưa ra **từng việc một, đúng lúc**, kèm một bước đầu làm được trong 2 phút.

![Các màn hình chính](docs/screens.png)

## Cách dùng hằng ngày

1. **Viết vào sổ.** Quy ước duy nhất: vẽ một ô vuông ☐ ở đầu mỗi dòng là việc cần làm.
2. **Chụp trang sổ.** App đọc các dòng có ô vuông, tách ngày giờ, và cho bạn xem lại trước khi lưu. Dòng nào không ghi giờ thì app gợi ý một giờ nhắc hợp với nội dung; gợi ý chỉ thành lời nhắc khi bạn chọn. Ghi nhanh cũng được gợi ý giờ theo cách đó.
3. **Làm từng việc.** Màn hình chính chỉ có một việc. Bấm "Chỉ làm 5 phút" để bắt đầu, "Để sau" để hẹn lại.
4. **Tối chụp lại trang.** App nhận các ô bạn đã tick. Việc còn lại: mai làm, chia nhỏ, hoặc bỏ.
5. **Sáng hôm sau** app gợi ý ba việc để bạn chép tay vào trang mới.

Khi một việc bị để sau đến lần thứ ba, app hỏi điều gì đang cản bạn (việc to quá, chưa rõ, thấy ngại) và viết lại việc đó thành một bước nhỏ hơn.

Không có chuỗi ngày, không có điểm, không có lời trách.

## Cần có

- Android 8.0 trở lên.
- **Khóa API Claude của riêng bạn** (tạo tại platform.claude.com), nhập trong Cài đặt. Phí tính theo lượt dùng và trả thẳng cho Anthropic. Không có khóa thì vẫn ghi nhanh và được nhắc, nhưng app không đọc được trang sổ.

## Dữ liệu của bạn

- Danh sách việc và ảnh trang sổ chỉ lưu trên máy.
- Ảnh trang sổ và nội dung ghi nhanh được gửi tới Claude API của Anthropic để đọc. App dùng model `claude-opus-5-6`; model này yêu cầu tài khoản API cho phép lưu dữ liệu 30 ngày.
- Khóa API được mã hóa bằng Android Keystore.

## Build

Cần JDK 17 trở lên và Android SDK (platform 36).

```
./gradlew :core:test              # kiểm thử phần logic, không cần Android SDK
./gradlew :app:testDebugUnitTest  # vẽ từng màn hình ra ảnh trong app/build/screens
./gradlew :app:assembleDebug      # tạo app/build/outputs/apk/debug/app-debug.apk
```

Bản debug ký bằng `debug.keystore` có sẵn trong repo, để bản build từ máy nào cũng cài đè được lên nhau. Khóa này chỉ dùng cho bản thử, không dùng để phát hành.

## Cấu trúc

- `core/`: Kotlin thuần, không phụ thuộc Android. Mô hình dữ liệu, lưu file, chọn việc "bây giờ", hẹn lại, nhắc việc, gộp kết quả chụp trang, gọi Claude API.
- `app/`: giao diện Jetpack Compose, thông báo, widget.

Font chữ: Be Vietnam Pro (giấy phép OFL, xem `app/BeVietnamPro-OFL.txt`).
