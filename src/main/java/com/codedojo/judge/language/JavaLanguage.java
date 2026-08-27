package com.codedojo.judge.language;

import org.springframework.stereotype.Component;

@Component
public class JavaLanguage implements Language {
    public String name() {
        return "Java";
    }

    public String sourceFileName() {
        return "Main.java";
    }

    public String[] compileCommand(String sourceFile) {
        return new String[]{"javac", sourceFile};
    }

    public String[] runCommand(String className) {
        return new String[]{"java", "-Xmx512m", "-XX:ActiveProcessorCount=1", "Main"};
    }

    public String template() {
        return "import java.util.*;\n\npublic class Main {\n"
                + "    public static void main(String[] args) {\n"
                + "        Scanner sc = new Scanner(System.in);\n"
                + "        // TODO: 读输入、打印输出\n"
                + "    }\n}\n";
    }
}
