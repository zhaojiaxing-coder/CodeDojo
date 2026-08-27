export type Language = 'java' | 'python' | 'go';

export const LANGUAGES: Language[] = ['java', 'python', 'go'];

export const LANGUAGE_LABELS: Record<Language, string> = {
  java: 'Java',
  python: 'Python',
  go: 'Go',
};

export const PY_TEMPLATE = `import sys

def main():
    data = sys.stdin.read().strip().split()
    # TODO: 在这里实现你的算法
    print()

if __name__ == "__main__":
    main()
`;

export const GO_TEMPLATE = `package main

import "fmt"

func main() {
    // TODO: 在这里实现你的算法
    fmt.Println()
}
`;

/** 每种语言的通用模板；java 用题目自带的 mainTemplate */
export function templateFor(lang: Language, mainTemplate: string): string {
  if (lang === 'python') return PY_TEMPLATE;
  if (lang === 'go') return GO_TEMPLATE;
  return mainTemplate;
}

/** Monaco 的语言 id 与小写语言名一致 */
export function monacoLang(lang: Language): string {
  return lang;
}
