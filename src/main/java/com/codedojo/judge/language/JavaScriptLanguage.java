package com.codedojo.judge.language;

import org.springframework.stereotype.Component;

@Component
public class JavaScriptLanguage implements Language {
    public String name() {
        return "JavaScript";
    }

    public String sourceFileName() {
        return "main.js";
    }

    public String[] compileCommand(String sourceFile) {
        // node --check 只做语法检查，失败即 CE，不进入运行
        return new String[]{"node", "--check", sourceFile};
    }

    public String[] runCommand(String className) {
        return new String[]{"node", "main.js"};
    }

    public String template() {
        return "const fs = require('fs');\n\n"
                + "function main() {\n"
                + "    const data = fs.readFileSync(0, 'utf8').trim().split(/\\s+/);\n"
                + "    // TODO: 在这里实现你的算法\n"
                + "    console.log();\n"
                + "}\n\n"
                + "main();\n";
    }
}
