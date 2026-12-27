# Yoosee Morphe Patches (`com.yoosee` 6.48.1)

Bộ Morphe Patches tùy chỉnh cho ứng dụng **Yoosee 6.48.1**, đi kèm menu **Cài đặt Yoosee Mod** ngay bên trong màn hình Cài đặt của app.

## Các patch bao gồm

1. **`Yoosee Mod Settings`** (bắt buộc / phụ thuộc của các patch khác)
   - Khởi tạo `SharedPreferences("morphe_yoosee_mod")` ngay trong `YooseeApplication.onCreate()`.
   - Chèn mục **"Cài đặt Yoosee Mod"** ngay phía trên mục **Giới thiệu** (`center_about`) trong `SettingFrag.initViewCreate()`.
   - Gắn phím tắt dự phòng: **nhấn giữ icon bánh răng cài đặt** (`sys_set`) để mở menu Mod Settings.
   - Cho phép mở nhanh `ComposeDebugActivity` (Menu Debug nội bộ của app).

2. **`Block Yoosee Ads`**
   - Chặn phân giải vị trí quảng cáo tại `GwAdManager.getPositionId(GwellAdType)`.
   - Tách riêng **Quảng cáo Splash & Banner** (`block_ads`, mặc định bật) và **Video thưởng / Rewarded Ad** (`block_reward_ads`, mặc định tắt để vẫn dùng tính năng đổi điểm/free-ad nếu muốn).
   - Ẩn **tab H5 / Mall** (`GwAdManager.isShowH5Ad()` và `ll_mall`).
   - Ẩn nút **"Bỏ quảng cáo"** (`FreeAdButton`).

3. **`Block Yoosee Ad & Sensors Tracking`**
   - Tắt upload thống kê quảng cáo định kỳ (`GwAdManager.uploadAdData()`).
   - Tắt gửi event tracking qua **SensorsData** (`SensorsDataAPI.track(String, JSONObject)`).

4. **`Block Yoosee Promo Banners & Popups`**
   - Chặn toàn bộ banner khuyến mãi nội bộ (`Gói tháng mua 1 tặng 1`, `Gói năm tặng 3 tháng`) và icon nổi góc phải từ `NoticeMgrApiImpl` (`getHomeBanner`, `getMyBanner`, `getFloatBanner`, `getDevListTopBanner`, `getEventPageBanner`, `getMonitorEventBanner`, `getMonitorFloatBanner`, `getMainHeadBanner`, `obtainNextMonitorEventBanner`, `obtainNextMonitorFloatBanner`).
   - Chặn popup toàn màn hình quảng bá (`Hình ảnh sắc nét với AI`, `Tham gia Cộng đồng Nhận Quà Thưởng`) từ `NoticeMgrApiImpl.getMainNotice()` và `getPushMainNotice()`.

## Cách build

Yêu cầu: **JDK 21+** và **Android SDK** (đặt biến môi trường `ANDROID_HOME`).

```bash
./gradlew buildAndroid
```

File bundle patch `.mpp` sẽ được tạo tại:

```text
patches/build/libs/patches-*.mpp
```

Sau đó dùng [Morphe Desktop](https://github.com/MorpheApp/morphe-desktop) hoặc **Morphe Manager** để áp dụng file `.mpp` vào file APK/XAPK của Yoosee `6.48.1`.

## Lưu ý
- Các tùy chọn được lưu cục bộ trong `SharedPreferences("morphe_yoosee_mod")`; sau khi bấm **Lưu**, nên khởi động lại app để mọi thay đổi có hiệu lực đầy đủ.
- Do APK sau khi patch cần ký lại, hãy đăng nhập bằng **Email / Số điện thoại + Mật khẩu** của Yoosee thay vì Google Sign-In.
