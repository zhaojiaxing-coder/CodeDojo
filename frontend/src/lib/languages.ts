import { apiFetch } from '../api/client';

export type Language = 'java' | 'python' | 'go' | 'javascript';

export const LANGUAGES: Language[] = ['java', 'python', 'go', 'javascript'];

export const LANGUAGE_LABELS: Record<Language, string> = {
  java: 'Java',
  python: 'Python',
  go: 'Go',
  javascript: 'JavaScript',
};

/** 模板从后端拿（GET /api/languages），新增语言时同步扩展前端枚举/列表 */
export async function fetchLanguageTemplates(): Promise<
  Record<string, string>
> {
  const list =
    await apiFetch<{ name: string; template: string }[]>('/languages');
  return Object.fromEntries(list.map((l) => [l.name, l.template]));
}

/** 每种语言的模板：java 用题目自带的 mainTemplate，其他语言用后端通用模板 */
export function templateFor(
  lang: Language,
  mainTemplate: string,
  templates: Record<string, string>,
): string {
  if (lang === 'java') return mainTemplate;
  return templates[LANGUAGE_LABELS[lang]] ?? '';
}

/** Monaco 的语言 id 与小写语言名一致 */
export function monacoLang(lang: Language): string {
  return lang;
}
