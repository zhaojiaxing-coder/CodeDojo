package com.codedojo.judge.language;

import org.springframework.stereotype.Component;

@Component
public class GoLanguage implements Language {
    public String name() {
        return "Go";
    }

    public String sourceFileName() {
        return "main.go";
    }

    public String[] compileCommand(String sourceFile) {
        // go build 单文件，失败即 CE
        return new String[]{"go", "build", "-o", "main", sourceFile};
    }

    public String[] runCommand(String className) {
        return new String[]{"./main"};
    }

    public String template() {
        return "package main\n\n"
                + "import \"fmt\"\n\n"
                + "func main() {\n"
                + "    // TODO: 在这里实现你的算法\n"
                + "    fmt.Println()\n"
                + "}\n";
    }
}
