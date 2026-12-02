#!/usr/bin/env node
'use strict';

/*
 * 生成「基本逻辑自洽」的随机个人信息，输出 SQL（INSERT 批次）。
 *
 * 逻辑保证：
 *   - 省/市/区来自同一个行政区划元组，地址与身份证前 6 位一致；
 *   - 身份证 18 位：6 位地区 + 8 位出生日期 + 3 位顺序码 + 1 位校验位（GB 11643 mod 11-2）；
 *   - 顺序码最后一位与性别一致（奇男偶女）；
 *   - 银行卡 16/19 位，以常见 BIN 开头，最后一位为 Luhn 校验位；
 *   - 手机号为 11 位、合法号段；邮箱为合法格式。
 *
 * 用法：
 *   # 直接管道给 mysql（推荐）
 *   node gen_personal_info.js --total 500000 --batch 2000 --truncate \
 *     | mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 test_db
 *
 *   # 或先生成 SQL 文件再导入
 *   node gen_personal_info.js --total 500000 --batch 2000 --truncate > personal_info.sql
 *   mysql -h 127.0.0.1 -P 3306 -u root -p --default-character-set=utf8mb4 test_db < personal_info.sql
 *
 *   # 只校验生成逻辑，不输出 SQL
 *   node gen_personal_info.js --validate --total 10000
 *
 * 参数：
 *   --total N      生成行数，默认 500000
 *   --batch N      每条 INSERT 的行数，默认 2000（太大可能超过 max_allowed_packet）
 *   --table NAME   表名，默认 personal_info
 *   --truncate     生成前先 TRUNCATE
 *   --no-create    不输出 CREATE TABLE（表已存在时用）
 *   --validate     只校验生成逻辑
 */

const REGIONS = [
  // [省, 市, 区, 行政区划代码]
  ['北京市', '北京市', '东城区', '110101'],
  ['北京市', '北京市', '朝阳区', '110105'],
  ['上海市', '上海市', '浦东新区', '310115'],
  ['广东省', '广州市', '天河区', '440106'],
  ['广东省', '深圳市', '南山区', '440305'],
  ['浙江省', '杭州市', '西湖区', '330106'],
  ['江苏省', '南京市', '玄武区', '320102'],
  ['四川省', '成都市', '武侯区', '510107'],
  ['湖北省', '武汉市', '洪山区', '420111'],
  ['陕西省', '西安市', '雁塔区', '610113'],
  ['山东省', '济南市', '历下区', '370102'],
  ['福建省', '厦门市', '思明区', '350203'],
  ['湖南省', '长沙市', '岳麓区', '430104'],
  ['河南省', '郑州市', '金水区', '410105'],
  ['辽宁省', '沈阳市', '和平区', '210102'],
  ['重庆市', '重庆市', '渝北区', '500112']
];

const SURNAMES = Array.from('赵钱孙李周吴郑王冯陈褚卫蒋沈韩杨朱秦尤许何吕施张孔曹严华金魏陶姜');
const GIVEN = Array.from('伟芳娜秀英敏静丽强磊军洋勇艳杰娟涛明超霞平刚桂英华玉兰萍红梅琳晶欣怡');
const STREETS = ['人民路', '建设路', '中山路', '解放路', '文化路', '长江路', '黄河路', '科技路', '学院路', '和平路', '光明路', '新华路'];
const DOMAINS = ['qq.com', '163.com', 'gmail.com', 'outlook.com', '126.com', 'sina.com'];
const PHONE_PREFIX = [
  '138', '139', '135', '136', '137', '150', '151', '152', '157', '158', '159',
  '182', '183', '184', '187', '188', '189', '177', '176', '173', '199', '166',
  '131', '132', '155', '156', '185', '186'
];
const BANK_BINS = ['622202', '621700', '622848', '622588', '622260', '622262', '621661', '622700'];
const BANK_LENGTHS = [16, 19];

const ID_WEIGHTS = [7, 9, 10, 5, 8, 4, 2, 1, 6, 3, 7, 9, 10, 5, 8, 4, 2];
const ID_CODES = '10X98765432';

const CREATE_SQL = `CREATE TABLE IF NOT EXISTS \`personal_info\` (
  \`id\`         BIGINT UNSIGNED NOT NULL AUTO_INCREMENT COMMENT '主键',
  \`name\`       VARCHAR(32)  NOT NULL COMMENT '姓名',
  \`gender\`     TINYINT      NOT NULL COMMENT '性别：1 男 / 2 女',
  \`birth_date\` DATE         NOT NULL COMMENT '出生日期',
  \`province\`   VARCHAR(32)  NOT NULL COMMENT '省',
  \`city\`       VARCHAR(32)  NOT NULL COMMENT '市',
  \`district\`   VARCHAR(32)  NOT NULL COMMENT '区/县',
  \`address\`    VARCHAR(255) NOT NULL COMMENT '详细地址',
  \`email\`      VARCHAR(64)  NOT NULL COMMENT '邮箱',
  \`phone\`      VARCHAR(20)  NOT NULL COMMENT '手机号',
  \`id_card\`    VARCHAR(18)  NOT NULL COMMENT '身份证号（含校验位）',
  \`bank_card\`  VARCHAR(20)  NOT NULL COMMENT '银行卡号（含 Luhn 校验位）',
  \`created_at\` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  PRIMARY KEY (\`id\`),
  KEY \`idx_phone\` (\`phone\`),
  KEY \`idx_id_card\` (\`id_card\`),
  KEY \`idx_bank_card\` (\`bank_card\`),
  KEY \`idx_email\` (\`email\`),
  KEY \`idx_region\` (\`province\`, \`city\`, \`district\`)
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_unicode_ci COMMENT = '随机生成的个人信息测试数据';`;

// ---------- 随机工具 ----------
function randInt(max) { return Math.floor(Math.random() * max); }
function pick(arr) { return arr[randInt(arr.length)]; }
function digits(n) { let s = ''; for (let i = 0; i < n; i++) s += randInt(10); return s; }
function pad(n, w) { return String(n).padStart(w, '0'); }
function sqlString(s) { return "'" + String(s).replace(/'/g, "''") + "'"; }

// ---------- 字段生成 ----------
function genName() {
  const givenCount = Math.random() < 0.5 ? 1 : 2;
  let g = '';
  for (let i = 0; i < givenCount; i++) g += pick(GIVEN);
  return pick(SURNAMES) + g;
}

function genGender() { return Math.random() < 0.5 ? 1 : 2; }

function genBirthDate() {
  const start = Date.UTC(1960, 0, 1);
  const end = Date.UTC(2005, 11, 31);
  const d = new Date(start + randInt(end - start + 1));
  return `${d.getUTCFullYear()}-${pad(d.getUTCMonth() + 1, 2)}-${pad(d.getUTCDate(), 2)}`;
}

function genAddress(province, city, district) {
  const head = province + (city === province ? '' : city) + district;
  return head + pick(STREETS) + (randInt(999) + 1) + '号'
    + (randInt(30) + 1) + '栋' + (randInt(20) + 1) + '0' + (randInt(9) + 1) + '室';
}

function genEmail(seq) {
  const chars = 'abcdefghijklmnopqrstuvwxyz0123456789';
  let user = 'user';
  for (let i = 0; i < 8; i++) user += chars[randInt(chars.length)];
  return user + seq + '@' + pick(DOMAINS);
}

function genPhone() { return pick(PHONE_PREFIX) + digits(8); }

// 身份证校验位（GB 11643-1999，mod 11-2）
function idCheckDigit(body17) {
  let sum = 0;
  for (let i = 0; i < 17; i++) sum += Number(body17[i]) * ID_WEIGHTS[i];
  return ID_CODES[sum % 11];
}

function genIdCard(regionCode, birthDate, gender) {
  // 顺序码最后一位：男奇数、女偶数
  const seq = randInt(500) * 2 + (gender === 1 ? 1 : 0);
  const body = regionCode + birthDate.replace(/-/g, '') + pad(seq, 3);
  return body + idCheckDigit(body);
}

// Luhn 校验位
function luhnCheckDigit(body) {
  let sum = 0;
  for (let i = 0; i < body.length; i++) {
    let d = Number(body[body.length - 1 - i]);
    if (i % 2 === 0) {
      d *= 2;
      if (d > 9) d -= 9;
    }
    sum += d;
  }
  return String((10 - (sum % 10)) % 10);
}

function luhnValid(number) {
  let sum = 0;
  let alt = false;
  for (let i = number.length - 1; i >= 0; i--) {
    let d = Number(number[i]);
    if (alt) { d *= 2; if (d > 9) d -= 9; }
    sum += d;
    alt = !alt;
  }
  return sum % 10 === 0;
}

function genBankCard() {
  const bin = pick(BANK_BINS);
  const len = pick(BANK_LENGTHS);
  const body = bin + digits(len - bin.length - 1);
  return body + luhnCheckDigit(body);
}

function genRow(seq) {
  const [province, city, district, regionCode] = pick(REGIONS);
  const gender = genGender();
  const birthDate = genBirthDate();
  return {
    region_code: regionCode,
    name: genName(),
    gender,
    birth_date: birthDate,
    province,
    city,
    district,
    address: genAddress(province, city, district),
    email: genEmail(seq),
    phone: genPhone(),
    id_card: genIdCard(regionCode, birthDate, gender),
    bank_card: genBankCard()
  };
}

// ---------- 校验 ----------
function validateRow(r) {
  if (!/^1[3-9]\d{9}$/.test(r.phone)) return 'phone';
  if (!/^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(r.email)) return 'email';
  if (!r.address.includes(r.province) || !r.address.includes(r.district)) return 'address';
  if (r.id_card.length !== 18) return 'id_length';
  if (r.id_card.slice(0, 6) !== r.region_code) return 'id_region';
  if (r.id_card.slice(6, 14) !== r.birth_date.replace(/-/g, '')) return 'id_birth';
  if (Number(r.id_card[16]) % 2 !== (r.gender === 1 ? 1 : 0)) return 'id_gender';
  if (idCheckDigit(r.id_card.slice(0, 17)) !== r.id_card[17]) return 'id_check';
  if (r.bank_card.length !== 16 && r.bank_card.length !== 19) return 'bank_length';
  if (!BANK_BINS.includes(r.bank_card.slice(0, 6))) return 'bank_bin';
  if (!luhnValid(r.bank_card)) return 'bank_luhn';
  return null;
}

// ---------- 输出 ----------
function write(s) {
  return new Promise((resolve) => {
    if (process.stdout.write(s)) resolve();
    else process.stdout.once('drain', resolve);
  });
}

function parseArgs(argv) {
  const a = { total: 500000, batch: 2000, table: 'personal_info', create: true, truncate: false, validate: false };
  for (let i = 0; i < argv.length; i++) {
    const k = argv[i];
    if (k === '--total') a.total = Number(argv[++i]);
    else if (k === '--batch') a.batch = Number(argv[++i]);
    else if (k === '--table') a.table = argv[++i];
    else if (k === '--truncate') a.truncate = true;
    else if (k === '--no-create') a.create = false;
    else if (k === '--validate') a.validate = true;
    else if (k === '--help' || k === '-h') { printHelp(); process.exit(0); }
    else { console.error('未知参数：' + k); process.exit(1); }
  }
  if (!Number.isInteger(a.total) || a.total <= 0) { console.error('--total 必须是正整数'); process.exit(1); }
  if (!Number.isInteger(a.batch) || a.batch <= 0) { console.error('--batch 必须是正整数'); process.exit(1); }
  return a;
}

function printHelp() {
  console.error(`用法：
  node gen_personal_info.js [--total 500000] [--batch 2000] [--table personal_info] [--truncate] [--no-create]
  node gen_personal_info.js --validate --total 10000
输出：stdout 为 SQL，stderr 为进度。`);
}

(async function main() {
  const args = parseArgs(process.argv.slice(2));

  if (args.validate) {
    for (let i = 1; i <= args.total; i++) {
      const row = genRow(i);
      const bad = validateRow(row);
      if (bad) { console.error('校验失败：' + bad + '，行：' + JSON.stringify(row)); process.exit(1); }
    }
    console.error(`校验通过：${args.total} 行（身份证校验位 / 银行卡 Luhn / 省市区一致性 / 手机号 / 邮箱）`);
    return;
  }

  if (args.create) await write(CREATE_SQL + '\n');
  if (args.truncate) await write(`TRUNCATE TABLE \`${args.table}\`;\n`);

  const columns = '(`name`,`gender`,`birth_date`,`province`,`city`,`district`,`address`,`email`,`phone`,`id_card`,`bank_card`)';
  let batch = [];
  for (let i = 1; i <= args.total; i++) {
    batch.push(genRow(i));
    if (batch.length >= args.batch || i === args.total) {
      const values = batch.map((r) => '(' + [
        sqlString(r.name), r.gender, sqlString(r.birth_date),
        sqlString(r.province), sqlString(r.city), sqlString(r.district), sqlString(r.address),
        sqlString(r.email), sqlString(r.phone), sqlString(r.id_card), sqlString(r.bank_card)
      ].join(',') + ')').join(',');
      await write(`INSERT INTO \`${args.table}\` ${columns} VALUES ${values};\n`);
      batch = [];
      if (i % (args.batch * 10) === 0 || i === args.total) {
        process.stderr.write(`generated ${i}/${args.total}\n`);
      }
    }
  }
})().catch((e) => { console.error(e); process.exit(1); });
