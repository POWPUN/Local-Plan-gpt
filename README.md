# Local Plan gpt

โปรเจกต์สำหรับพัฒนาระบบเชื่อมต่อ ChatGPT บน Android โดยใช้ Sign in with ChatGPT (SIWC) DevKit ของ OpenAI เพื่อเข้าสู่ระบบด้วยบัญชี ChatGPT และเรียกใช้งานโมเดล AI ผ่านสิทธิ์ของแพ็กเกจที่บัญชีได้รับ แล้วนำมาสร้างเป็น local api keyโดยไม่จำเป็นต้องใช้ OpenAI API Key

## คู่มือโปรเจกต์เดิม


ไคลเอนต์ข้อความสำหรับ Windows 11 พร้อม HTTP interface สำหรับสคริปต์ส่วนตัวของ Local Plan Notebook ในเครื่องเดียวกัน

## เปิด HTTP server

ติดตั้งและ login ตามหัวข้อถัดไป แล้วรัน node server.mjs ใน PowerShell โปรแกรมแสดงคีย์สุ่มที่ใช้ได้จนกด Ctrl+C เปิด PowerShell อีกหน้าต่างเพื่อทดสอบ ป้อนคีย์ที่ Read-Host เพื่อไม่ใส่ค่าในประวัติคำสั่ง

~~~powershell
$key = Read-Host 'Local key' -MaskInput
$headers = @{ Authorization = "Bearer $key" }
$body = @{ message = 'สวัสดี ตอบสั้น ๆ' } | ConvertTo-Json
Invoke-RestMethod http://127.0.0.1:8080/ask -Method Post -Headers $headers -ContentType 'application/json; charset=utf-8' -Body ([Text.Encoding]::UTF8.GetBytes($body))
~~~

ใช้ PowerShell 7 สำหรับ -MaskInput หากใช้ Windows PowerShell 5.1 ให้ใช้ Read-Host โดยตัด -MaskInput ออก รับรายชื่อโมเดลด้วย GET /models พร้อม header เดียวกัน ใส่ model ใน JSON เพื่อเลือก slug หรือใช้โมเดลตัวแรกของบัญชี ตรวจความพร้อมด้วย GET /health ปรับพอร์ตด้วย node server.mjs 8081 คีย์นี้ใช้เฉพาะ API ภายในของแอปนี้ หยุดเซิร์ฟเวอร์ก่อน logout

เริ่มใช้

แตก ZIP ก่อน เปิด PowerShell ในโฟลเดอร์ที่มี client.mjs ใช้ Node.js 24.21.0 ซึ่งเป็นรุ่นที่ทดสอบ ต้องมีอินเทอร์เน็ตสำหรับติดตั้งและใช้งานบริการ

~~~powershell
npm.cmd ci --ignore-scripts
npm.cmd test
node client.mjs login
node client.mjs status
node client.mjs models
~~~

เลือกบัญชีและอ่านหน้าขอสิทธิ์ของ Local Plan Notebook ในเบราว์เซอร์ ถ้าต้องการใช้สิทธิ์แผนให้อนุญาตในหน้านั้น เมื่อ status แสดง connected และ sharing เป็น true ให้เลือก slug จากรายการปัจจุบัน

~~~powershell
$model = Read-Host 'Model slug'
node client.mjs ask $model 'ตอบเป็นภาษาไทยว่าท้องฟ้ามีสีอะไร'
node client.mjs stream $model 'What color is a clear daytime sky?'
node client.mjs logout
node client.mjs status
~~~

ask คืนข้อความเมื่อสตรีมสำเร็จ ส่วน stream แสดงข้อความทันที ตรวจ $LASTEXITCODE หลังแต่ละคำสั่ง ถ้าไม่ใช่ 0 ข้อความที่ได้รับอาจเป็นเพียงบางส่วน ข้อความที่ใส่เป็นอาร์กิวเมนต์อาจปรากฏในประวัติ PowerShell จึงควรใช้คำถามทดสอบที่ไม่มีข้อมูลลับ

## สิทธิ์และข้อผิดพลาด

SDK ใช้โทเคนจาก OAuth ต่ออายุเมื่อจำเป็น และเรียกบัญชีเดียวกันทั้งตอนดึงโมเดลและส่งข้อความ การเรียกแต่ละครั้งต้องผ่านสิทธิ์ของบริการอีกครั้ง เมื่อพบ sign_in_required หรือ reauth_required ให้ตรวจ status และล็อกอินใหม่ หาก sharing_not_enabled ให้ตรวจการยินยอม หากโมเดลใช้ไม่ได้ให้ดึง models ใหม่ หาก quota หมดให้ตรวจ Settings > Usage และรอรอบถัดไป หากเครือข่ายขาดให้ตรวจการเชื่อมต่อก่อนเริ่มคำขอใหม่ แอปไม่มีช่องใส่ Platform API key ดูยอดการใช้และสิทธิ์ใช้เครดิตเพิ่มเติมของบัญชีได้ที่ [ChatGPT Usage](https://chatgpt.com/settings/usage)

ข้อมูลเซสชันที่ SDK บันทึกใช้ Windows DPAPI ผูกกับผู้ใช้ Windows ปัจจุบัน หลัง logout SDK เก็บข้อมูลลงทะเบียนไว้สำหรับเชื่อมใหม่ หากถอนการติดตั้ง ให้ออกจากระบบ ปิดโปรแกรม แล้วลบโฟลเดอร์แอปที่แตก ZIP และโฟลเดอร์ LocalPlanNotebook ใน %LOCALAPPDATA% หากต้องการลบการเชื่อมโยงในบัญชีด้วย ให้ตรวจ Login connections ใน ChatGPT

## หลักฐานวันที่ 28 พฤศจิกายน 2026

- Windows 11 x64 และ Node.js 24.21.0
- Build @siwc/local 0.1.0 จาก [ซอร์สทางการที่ใช้จริง](https://github.com/openai/sign-in-with-chatgpt-devkit/tree/0a36fefeb913055c8c7a1a29b63d82b96b2e841a) ตัวแพ็กเกจใน vendor มีใบอนุญาต Noncommercial และ third-party notices
- ล็อกอินผ่าน SDK สำเร็จ connected และ sharing=true ดึงได้ 10 โมเดลในเวลาทดสอบ
- gpt-6.2-sol ผ่าน ask ภาษาไทย ได้ “ท้องฟ้าตอนกลางวันมักเป็นสีฟ้า” และ stream ภาษาอังกฤษ ได้ “Blue” ทั้งสองคำขอจบสำเร็จ
- หลัง logout ได้ disconnected และ sharing=false การดึง models ถูกปฏิเสธด้วย sign_in_required และ exit code 1
- npm test ผ่าน 5 กรณี ครอบคลุม DPAPI จริงและข้อมูลที่ถูกแก้ไข ส่วนกรณีข้อความ โมเดล และสตรีมผิดพลาดใช้ SDK จำลอง
- ชุดทดสอบต้นทางผ่าน 56 ข้าม 1 (กรณีสิทธิ์ไฟล์ของ Unix) ดู sdk-tests.txt กรณีต่ออายุเซสชันเป็นการจำลอง ไม่ได้รอให้โทเคนบัญชีจริงหมดอายุหรือใช้โควตาจนหมด
- ตรวจเส้นทาง OAuth plan usage ได้ตั้งแต่ต้นจนจบ ยังไม่ได้ตรวจยอดก่อนและหลังที่ Settings > Usage หรือใบแจ้งยอดของบัญชี

## อ้างอิง

[SIWC plan usage](https://developers.openai.com/siwc/token-sharing-open-source) · [โมเดลและการเรียก Responses](https://developers.openai.com/siwc/token-sharing-open-source/models-and-inference) · [ข้อจำกัด preview](https://developers.openai.com/siwc/token-sharing-open-source/preview-limitations)
