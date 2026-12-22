# EpicClaim Android

Ứng dụng Android tự động đăng nhập và nhận game miễn phí trên Epic Games Store ngay trên điện thoại (IP mạng riêng), hỗ trợ chạy nền và gửi thông báo qua Telegram Bot.

## Tính năng chính

- **Đăng nhập 1 lần qua WebView tích hợp**: Lưu cookie phiên (`EPIC_SESSION_AP`, `EPIC_SSO_RM`, `EPIC_EG1`) và tự làm mới phiên khi chạy nền.
- **Tự động tìm & nhận game miễn phí ($0.00)**:
  - Hỗ trợ tìm theo `All` (`Weekly` + `Promotion`), `Weekly`, hoặc `Promotion` (port từ `epicgames-freegames-node`).
  - Lọc quốc gia, blacklist game, kiểm tra sở hữu qua `getOffersValidation`, tự động chấp nhận EULA.
  - Tự động mở trang thanh toán trong WebView ẩn, bấm `Place Order` và xác nhận lại sở hữu sau khi nhận.
- **Chạy nền tự động (WorkManager)**:
  - Chu kỳ tùy chọn 6 giờ / 12 giờ / 24 giờ (mặc định hàng ngày), hoạt động trên mọi kết nối mạng (Wi-Fi / 4G / 5G).
  - Hỗ trợ xin quyền bỏ tối ưu pin cho Samsung / Android.
- **Thông báo Telegram Bot**:
  - Báo game đã nhận thành công kèm link cửa hàng.
  - Nếu thất bại hoặc bị chặn (Captcha / hết phiên), gửi kèm link checkout thủ công để nhận ngay chỉ với 1 chạm.

## Yêu cầu build

- Android Studio / JDK 17+
- Android SDK `compileSdk = 35`, `minSdk = 24`

```bash
./gradlew assembleDebug
```
