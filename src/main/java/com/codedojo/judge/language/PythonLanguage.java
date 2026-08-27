package com.codedojo.judge.language;

import org.springframework.stereotype.Component;

@Component
public class PythonLanguage implements Language {
    public String name() {
        return "Python";
    }

    public String sourceFileName() {
        return "main.py";
    }

    public String[] compileCommand(String sourceFile) {
        // py_compile 只做语法检查，失败即 CE，不进入运行
        return new String[]{"python3", "-m", "py_compile", sourceFile};
    }

    public String[] runCommand(String className) {
        return new String[]{"python3", "main.py"};
    }

    public String template() {
        return "import sys\n\n"
                + "def main():\n"
                + "    data = sys.stdin.read().strip().split()\n"
                + "    # TODO: 在这里实现你的算法\n"
                + "    print()\n\n"
                + "if __name__ == \"__main__\":\n"
                + "    main()\n";
    }
}
