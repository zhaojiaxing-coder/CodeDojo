/**
 * 端到端验证（真实浏览器）—— 可选执行，不进 CI。
 *
 * 为什么不做成 CI 里的常规步骤：它需要「本机 Chrome + 在跑的后端 + 已就绪的数据库
 * + 一个有题目和判题用例的题库」。CI 里要凑齐这些的代价远大于它带来的收益，
 * 而单测 + 契约测试（MSW + 真实抓包 fixture）已经覆盖了绝大部分逻辑。
 * 这个脚本的定位是**改动判题链路后的手工回归**，以及给「离线部署可用性」兜底。
 *
 * 依赖：playwright-core（不下载浏览器）+ 本机已安装的 Google Chrome。
 *
 * 用法：
 *   # 1) 起后端
 *   ./mvnw spring-boot:run
 *   # 2) 起前端 dev server（/api 会代理到 8080）
 *   pnpm dev
 *   # 3) 跑（默认连 http://localhost:5173）
 *   pnpm e2e
 *
 * 环境变量：
 *   BASE_URL            默认 http://localhost:5173
 *   E2E_USER / E2E_PASS 默认 contract_probe / Probe#20260910
 *   E2E_SKIP_OFFLINE=1  跳过离线模式检查
 *   E2E_SKIP_RESPONSIVE=1 跳过响应式检查
 */

import { chromium } from 'playwright-core';

const BASE = process.env.BASE_URL || 'http://localhost:5173';
const USER = process.env.E2E_USER || 'contract_probe';
const PASS = process.env.E2E_PASS || 'Probe#20260910';
const SLUG = 'longest-substring-without-repeating-characters';
const TITLE = '无重复字符的最长子串';

const VALID_JAVA = `import java.util.*;
public class Main {
    public static void main(String[] args) {
        Scanner sc = new Scanner(System.in);
        String s = sc.nextLine();
        System.out.println(s.length());
    }
}`;
const BROKEN_JAVA = 'public class Main { this is not java }';

let failures = 0;
let checks = 0;

function ok(label, cond, extra = '') {
  checks++;
  if (!cond) failures++;
  console.log(`${cond ? '✅' : '❌'} ${label}${extra ? ' — ' + extra : ''}`);
}

function section(title) {
  console.log(`\n\x1b[36m▸ ${title}\x1b[0m`);
}

async function login(page) {
  await page.goto(`${BASE}/login`, { waitUntil: 'networkidle' });
  await page.getByLabel('用户名').fill(USER);
  await page.getByLabel('密码').fill(PASS);
  await page.getByRole('button', { name: /登录/ }).click();
  await page.waitForURL(/\/questions/, { timeout: 20000 });
}

/** 通过 Monaco 的 model 写入代码：逐字符打字会被自动补全括号破坏 */
async function setCode(page, text) {
  await page.waitForFunction(
    () => window.monaco && window.monaco.editor.getModels().length > 0,
    { timeout: 45000 },
  );
  await page.evaluate((code) => {
    window.monaco.editor.getModels()[0].setValue(code);
  }, text);
  await page.waitForTimeout(300);
}

async function waitVerdict(page) {
  await page.waitForFunction(
    () => {
      const el = document.querySelector('.r-verdict');
      return el && el.textContent && !el.textContent.includes('判题中');
    },
    { timeout: 90000 },
  );
  return page.locator('.r-verdict').first().innerText();
}

async function openProblem(page) {
  await page.goto(`${BASE}/questions/${SLUG}`, { waitUntil: 'networkidle' });
  await page.waitForSelector('.stmt h1', { timeout: 20000 });
}

// ---------------------------------------------------------------- 主链路

async function mainFlow(browser) {
  section('主链路：登录 → 题库 → 开题 → 运行 → 提交');
  const page = await browser.newPage();
  const consoleErrors = [];
  page.on('console', (m) => {
    if (m.type() === 'error') consoleErrors.push(m.text());
  });
  page.on('pageerror', (e) => consoleErrors.push(`pageerror: ${e.message}`));

  await login(page);
  ok('登录后跳转题库', page.url().includes('/questions'));

  await page.waitForSelector('.p-row', { timeout: 20000 });
  ok('题库列表渲染', (await page.locator('.p-row').count()) > 0);

  await page.locator('.p-row').first().locator('button').first().click();
  await page.waitForTimeout(600);
  ok(
    '点收藏星标不触发导航（嵌套交互元素回归）',
    page.url().endsWith('/questions'),
    page.url(),
  );

  await openProblem(page);
  ok(
    '题目详情渲染',
    (await page.locator('.stmt h1').innerText()).includes(TITLE),
  );
  ok(
    '上一题/下一题渲染（后端 neighbors 接口）',
    (await page.getByRole('button', { name: /上一题/ }).count()) === 1 &&
      (await page.getByRole('button', { name: /下一题/ }).count()) === 1,
  );
  ok(
    '题面列表有序号点（移除 Tailwind preflight 的回归点）',
    (await page
      .locator('.problem-html ul')
      .first()
      .evaluate((el) => getComputedStyle(el).listStyleType)) === 'disc',
  );

  await setCode(page, VALID_JAVA);
  ok('official 模式出结果', (await runAndWait(page)) === '解答错误');
  ok(
    'official 模式逐用例展示',
    (await page.locator('.r-cases .r-case').count()) > 0,
  );

  await setCode(page, BROKEN_JAVA);
  ok('编译错误被判为 CE', (await runAndWait(page)) === '编译错误');
  const ceText = await page
    .locator('[data-testid="compile-error"]')
    .first()
    .innerText()
    .catch(() => '');
  ok(
    '编译错误原文可见（回归：原来只有一句红字）',
    ceText.includes('错误'),
    ceText.replace(/\s+/g, ' ').slice(0, 42),
  );
  ok(
    '编译错误用的是 CE 色调（红色），不是平台色',
    (
      (await page.locator('.r-verdict').first().getAttribute('class')) || ''
    ).includes('wa'),
  );

  await setCode(page, VALID_JAVA);
  await page.getByLabel('测试用例输入').fill('abcd');
  ok('单输入跑通显示为「运行成功」', (await runAndWait(page)) === '运行成功');
  ok(
    '「运行成功」是成功色 ac（回归：红色 OK）',
    (
      (await page.locator('.r-verdict').first().getAttribute('class')) || ''
    ).includes('ac'),
  );

  const javaModel = await page.evaluate(() =>
    window.monaco.editor.getModels()[0].getValue(),
  );
  await page.locator('.lang-select').selectOption('python');
  await page.waitForTimeout(2500);
  const pyModel = await page.evaluate(() =>
    window.monaco.editor.getModels()[0].getValue(),
  );
  ok('切语言换成该语言模板', pyModel !== javaModel && pyModel.length > 0);
  ok(
    '草稿状态可见且非失败',
    !(await page.locator('.hint').innerText()).includes('失败'),
  );

  await page.locator('.lang-select').selectOption('java');
  await page.waitForTimeout(3000);
  ok(
    '切回 Java 保留刚才的代码（flush 旧语言草稿）',
    (
      await page.evaluate(() => window.monaco.editor.getModels()[0].getValue())
    ).includes('Scanner'),
  );

  await setCode(page, VALID_JAVA);
  await page.getByRole('button', { name: '提交' }).click();
  const submitVerdict = await waitVerdict(page);
  ok('提交拿到终态判定', submitVerdict.length > 0, submitVerdict);
  const panel = await page.locator('.result').innerText();
  ok('提交后显示用例通过数', /用例通过/.test(panel));
  ok(
    '提交后显示用例总览条（后端 results[]）',
    (await page.locator('[data-testid="case-strip"]').count()) > 0,
  );

  section('键盘无障碍');
  const splitter = page.locator('.splitter');
  await splitter.focus();
  ok(
    '分隔条可被键盘聚焦',
    await splitter.evaluate((el) => el === document.activeElement),
  );
  await page.keyboard.press('Home');
  await page.waitForTimeout(200);
  ok(
    'Home 收起用例面板',
    (await page.locator('.tc-panel').evaluate((el) => el.style.height)) ===
      '0px',
  );
  await page.keyboard.press('Enter');
  await page.waitForTimeout(200);
  ok(
    'Enter 恢复用例面板',
    (await page.locator('.tc-panel').evaluate((el) => el.style.height)) ===
      '130px',
  );

  const realErrors = consoleErrors.filter(
    (e) => !e.includes('favicon') && !e.includes('React DevTools'),
  );
  ok(
    '浏览器控制台无错误',
    realErrors.length === 0,
    realErrors.slice(0, 2).join(' | '),
  );

  await page.close();
}

async function runAndWait(page) {
  await page.getByRole('button', { name: '运行' }).click();
  return waitVerdict(page);
}

// ---------------------------------------------------- 离线 / 内网可用性

async function offlineFlow(browser) {
  section('离线可用性：阻断一切外部请求后编辑器仍可用');
  const page = await browser.newPage();
  const blocked = [];
  await page.route('**/*', (route) => {
    const url = route.request().url();
    if (
      url.startsWith(BASE) ||
      url.startsWith('data:') ||
      url.startsWith('blob:')
    ) {
      return route.continue();
    }
    blocked.push(url);
    return route.abort();
  });
  const errs = [];
  page.on('pageerror', (e) => errs.push(e.message));

  await login(page);
  ok('离线状态：登录可用', true);

  await openProblem(page);
  let editorReady = true;
  try {
    await page.waitForFunction(
      () =>
        window.monaco &&
        window.monaco.editor.getModels().length > 0 &&
        document.querySelectorAll('.monaco-host textarea').length > 0,
      { timeout: 45000 },
    );
  } catch {
    editorReady = false;
  }
  ok('离线状态：Monaco 加载成功（曾永久停在 Loading…）', editorReady);

  if (editorReady) {
    await page.evaluate((code) => {
      window.monaco.editor.getModels()[0].setValue(code);
    }, VALID_JAVA);
    await page.getByLabel('测试用例输入').fill('abcd');
    ok('离线状态：运行拿到结果', (await runAndWait(page)) === '运行成功');
  }

  ok(
    '离线状态：没有发出任何外部请求',
    blocked.length === 0,
    `${blocked.length} 个`,
  );
  ok(
    '离线状态：无页面级 JS 错误',
    errs.length === 0,
    errs.slice(0, 2).join(' | '),
  );
  await page.close();
}

// ------------------------------------------------------------ 响应式

async function responsiveFlow(browser) {
  section('响应式：窄屏无横向溢出、两栏退化为上下');
  const viewports = [
    { name: 'desktop-1440', width: 1440, height: 900 },
    { name: 'tablet-900', width: 900, height: 900 },
    { name: 'narrow-720', width: 720, height: 1000 },
    { name: 'phone-390', width: 390, height: 844 },
  ];

  for (const vp of viewports) {
    const page = await browser.newPage({
      viewport: { width: vp.width, height: vp.height },
    });
    await login(page);
    await page.waitForSelector('.p-row', { timeout: 20000 });
    await page.waitForTimeout(400);

    const listOverflow = await page.evaluate(
      () => document.documentElement.scrollWidth - window.innerWidth,
    );

    await openProblem(page);
    await page.waitForTimeout(1500);
    const detailOverflow = await page.evaluate(
      () => document.documentElement.scrollWidth - window.innerWidth,
    );
    const direction = await page.evaluate(
      () => getComputedStyle(document.querySelector('.wrap')).flexDirection,
    );

    ok(
      `${vp.name} 无横向溢出（题库 ${listOverflow}px / 详情 ${detailOverflow}px）`,
      listOverflow <= 1 && detailOverflow <= 1,
    );
    if (vp.width >= 1200) ok(`${vp.name} 保持左右两栏`, direction === 'row');
    else ok(`${vp.name} 退化为上下两段`, direction === 'column');

    await page.close();
  }
}

// ------------------------------------------------------------- 入口

const browser = await chromium
  .launch({ channel: 'chrome', headless: true })
  .catch((err) => {
    console.error(
      '无法启动 Chrome。本脚本用 playwright-core + 本机 Chrome（不下载浏览器），' +
        '请确认已安装 Google Chrome。\n原始错误：',
      err.message,
    );
    process.exit(2);
  });

try {
  await fetch(`${BASE}/`).catch(() => {
    throw new Error(
      `前端未在 ${BASE} 上运行，先执行 pnpm dev（或设置 BASE_URL）`,
    );
  });
} catch (err) {
  console.error(err.message);
  await browser.close();
  process.exit(2);
}

try {
  await mainFlow(browser);
  if (process.env.E2E_SKIP_OFFLINE !== '1') await offlineFlow(browser);
  if (process.env.E2E_SKIP_RESPONSIVE !== '1') await responsiveFlow(browser);
} finally {
  await browser.close();
}

console.log(
  failures === 0
    ? `\n\x1b[32m全部通过（${checks} 项）\x1b[0m`
    : `\n\x1b[31m${failures}/${checks} 项失败\x1b[0m`,
);
process.exit(failures === 0 ? 0 : 1);
