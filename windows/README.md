# Local Plan gpt บน Windows

แตก ZIP แล้วเปิด **Local Plan gpt.exe** โดยเก็บโฟลเดอร์ app และ runtime ไว้ข้างไฟล์ โปรแกรมมี Java Runtime สำหรับ Windows x64 ในตัว

หน้า **Run** แสดงการเชื่อมต่อ Local API การทดสอบโมเดล บัญชี ChatGPT และรายชื่อโมเดล เมื่อหน้าต่างแคบ การ์ดจะเรียงลงมาเป็นคอลัมน์เดียว ใช้ Ctrl+L เพื่อไปช่องคำถาม และ Ctrl+Enter เพื่อส่งคำถาม สลับไปหน้าตั้งค่าแล้วกลับมาได้โดยร่างคำถามและคำตอบยังอยู่

1. เลือก **เข้าสู่ระบบด้วย ChatGPT** ตรวจชื่อแอปและสิทธิ์ในเบราว์เซอร์ แล้วกลับมาที่หน้าต่างโปรแกรม รุ่น GUI เก็บเซสชันของตัวเอง ปุ่มโหลดรายชื่อโมเดลจะดึงรายการจากบัญชี
2. เลือกโมเดล พิมพ์คำถาม แล้วคลิก **ส่งคำถาม** เพื่อดูข้อความที่ทยอยกลับมา
3. สำหรับ UnityLocalizer ให้กด **เปิด Local API** แล้วคัดลอก Base URL และคีย์ ค่าเริ่มต้นคือ `http://127.0.0.1:8080/v1` หากพอร์ตมีโปรแกรมอื่นใช้อยู่ เลือกพอร์ตว่างในกล่องโต้ตอบแล้วคัดลอก URL ใหม่
4. API รองรับข้อความผ่าน `GET /v1/models`, `POST /v1/chat/completions` และ `POST /v1/responses` พร้อม Bearer key และ JSON หรือ SSE ตามคำขอ
5. ใน **การตั้งค่า** เลือกภาษา ธีม การเปิดแอปพร้อม Windows และพฤติกรรมของปุ่มย่อและปิดหน้าต่างได้แยกกัน หากต้องการให้ API รับคำขอต่อขณะย่อหรือซ่อนไว้ในถาดระบบ ให้เปิด **ทำงานเบื้องหลัง** ด้วย ดับเบิลคลิกไอคอนในถาดเพื่อกลับมา หรือเลือกปิดแอปจากเมนูไอคอน
6. ปุ่ม **GitHub** เปิดหน้าโปรเจกต์ในเบราว์เซอร์ รุ่นพกพาที่เปิดพร้อม Windows ใช้ทางลัดไปยัง EXE ปัจจุบัน หากย้ายโฟลเดอร์ ให้ปิดแล้วเปิดสวิตช์นี้อีกครั้งจากตำแหน่งใหม่
7. คลิกขวาที่ไอคอน **Local Plan GPT** ในถาดระบบได้ทั้งตอนเปิดหน้าต่างและตอนย่อ เมนูใช้เปิดหน้า Run หรือการตั้งค่า ดูเครดิต เปิดหรือหยุด Local API และคัดลอก Base URL หรือ API key ได้ ปุ่มคัดลอกคีย์พร้อมใช้เมื่อ API ทำงาน ถ้ายังไม่ได้เข้าสู่ระบบ เมนูจะแสดงปุ่มเข้าสู่ระบบแทนปุ่มเริ่ม API

คีย์อยู่ใน `%LOCALAPPDATA%\LocalPlanNotebook\local-api-key.dpapi` ซึ่งเป็นไฟล์เดียวกับ Start-API.bat บนเครื่องเดิม การรีเซ็ตจะเปลี่ยนคีย์ที่บันทึกไว้ เซิร์ฟเวอร์ .bat ที่เปิดอยู่จะอ่านคีย์ใหม่ตอนเปิดครั้งถัดไป เซสชัน GUI อยู่ใน desktop-session.dpapi ทั้งสองไฟล์เข้ารหัสด้วย DPAPI ของผู้ใช้ Windows

## บิลด์และทดสอบจากรากโปรเจกต์

ใช้ Windows และ JDK 21 x64 ที่มี jpackage ตั้ง JAVA_HOME ให้ชี้ไปที่ JDK

```powershell
.\windows\build.ps1 -Jdk $env:JAVA_HOME
```

สคริปต์แสดงโฟลเดอร์โปรแกรมเมื่อบิลด์สำเร็จ ซอร์ส Windows อยู่ใน windows/src และใช้ SessionAccount, Remote, LocalApi, ข้อความไทย/อังกฤษ และไอคอนจาก android/src/main

เปิด PowerShell ที่รากโปรเจกต์อีกครั้งเพื่อทดสอบ ชุดทดสอบใช้เซสชันและบริการ AI จำลอง ส่วนหน้าต่าง Windows, DPAPI และ HTTP บน loopback ใช้ของจริง

```powershell
New-Item -ItemType Directory -Force windows/build/test | Out-Null
& "$env:JAVA_HOME/bin/javac.exe" --release 21 -encoding UTF-8 -cp 'windows/build/input/*' -d windows/build/test windows/test/DesktopSmoke.java
& "$env:JAVA_HOME/bin/java.exe" -cp 'windows/build/test;windows/build/input/*' dev.localplan.notebook.DesktopSmoke
```

