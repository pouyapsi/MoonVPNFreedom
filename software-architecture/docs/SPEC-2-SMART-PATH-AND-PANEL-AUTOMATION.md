# SPEC-2-Smart-Path-and-Panel-Automation

## Background

پس از تکمیل PasarGuard، برنامه باید کیفیت مسیر مستقیم و Relay را اندازه‌گیری کند و فقط تغییراتی را نگه دارد که در آزمون بعدی باعث پایداری بهتر یا حداقل عدم افت معنی‌دار شوند. همچنین پیاده‌سازی پنل‌های بعدی باید بدون تکرار کد و براساس قرارداد API واقعی هر نسخه انجام شود.

## Requirements

### Must

- سنجش دستگاه تا سرور اصلی
- سنجش دستگاه تا Relay
- سنجش Relay تا سرور اصلی
- Latency، jitter، packet loss و امتیاز ترکیبی
- Snapshot قبل از تغییر
- Rollback خودکار در خطا یا افت
- فعال‌سازی BBR و fq فقط در صورت پشتیبانی
- حفظ کامل تنظیمات قبلی Core پاسارگارد
- عدم تغییر TCP Fast Open، MUX و MTU رابط شبکه بدون تست اختصاصی
- دکمهٔ مستقل در لیست سرورها
- معماری مستقل برای پنل‌های دیگر

### Should

- استفاده از پورت Inbound واقعی به‌جای اتکا به SSH
- تست چند پورت و انتخاب مسیر پایدارتر
- API discovery براساس نسخه نصب‌شده
- Backup دارای checksum

### Could

- Synthetic client test با هستهٔ کلاینت واقعی روی Android
- تست UDP پروتکل‌محور برای Hysteria2 و WireGuard
- نگهداری تاریخچهٔ Benchmark در Backend

### Won't — MVP

- تغییر Kernel
- MUX سراسری
- تغییر MTU کورکورانه
- بازکردن Firewall براساس حدس

## Method

```plantuml
@startuml
actor User
participant "SavedServersScreen" as UI
participant "SmartPathEngine" as Engine
participant "PathProbe" as Probe
participant "KernelTuning" as Kernel
participant "PanelAdapter" as Panel
participant "Main Server" as Main
participant Relay

User -> UI: بررسی و بهینه‌سازی مسیر
UI -> Engine: optimize(server)
Engine -> Probe: baseline direct
Probe -> Main: TCP tests on live inbound ports
Engine -> Probe: baseline relay legs
Probe -> Relay: device -> relay
Relay -> Main: relay -> main
Engine -> Kernel: snapshot + guarded tuning
Kernel -> Main: BBR/fq/keepalive/MTU probing
Kernel -> Relay: same policy
Engine -> Panel: snapshot + PasarGuard Core sockopt
Panel -> Main: API GET/PUT/GET verify
Engine -> Probe: post-change tests
alt improved or within policy
  Engine -> UI: keep + report
else degraded or failed
  Engine -> Panel: rollback Core
  Engine -> Kernel: rollback sysctl
  Engine -> UI: rollback report
end
@enduml
```

امتیاز مسیر:

`score = median + 2*jitter + 12*lossPercent + 0.35*(p95-median)`

این وزن‌دهی Packet loss را مهم‌تر از کاهش جزئی Ping می‌داند.

## Implementation

- `feature/pathoptimizer/model`: مدل‌ها و امتیازدهی
- `feature/pathoptimizer/probe`: تست TCP محلی و از Relay
- `feature/pathoptimizer/tuning`: Snapshot، BBR/fq و Rollback
- `feature/pathoptimizer/panel`: Adapter پاسارگارد
- `feature/pathoptimizer/engine`: تراکنش کامل
- `feature/pathoptimizer/ui`: صفحهٔ Compose
- `automation/panelv2`: Command Catalog و Coordinator پنل‌های بعدی

## Milestones

1. Build سبز و اتصال صفحه
2. تست روی سرور PasarGuard بدون Relay
3. تست روی PasarGuard با Relay
4. آزمون اجباری Rollback
5. تکمیل Sanaei 3x-ui با OpenAPI نسخه نصب‌شده
6. تکمیل Marzban و Marzneshin
7. تکمیل Alireza x-ui، Remnawave و Hiddify

## Gathering Results

- درصد موفقیت اتصال قبل و بعد
- Median و P95 latency
- Jitter
- Packet loss
- تعداد Rollback
- مدت اجرای فرایند
- نرخ خطای API پنل
- موفقیت ساخت و حذف Test user

## Need Professional Help in Developing Your Architecture?

Please contact me at [sammuti.com](https://sammuti.com) :)
