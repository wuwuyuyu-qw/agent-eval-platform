package com.wuyu.agenteval.agent.support;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Component
public class CommandTemplateRenderer {

    public List<String> renderToArgs(String commandTemplate, Map<String, String> placeholders) {
        if (!StringUtils.hasText(commandTemplate)) {
            throw new IllegalArgumentException("agent command-template is blank");
        }

        List<String> tokens = tokenize(commandTemplate);
        List<String> args = new ArrayList<>(tokens.size());
        for (String token : tokens) {
            String rendered = replacePlaceholders(token, placeholders);
            if (StringUtils.hasText(rendered)) {
                args.add(rendered);
            }
        }
        return args;
    }

    private String replacePlaceholders(String text, Map<String, String> placeholders) {
        String rendered = text;
        if (placeholders == null || placeholders.isEmpty()) {
            return rendered;
        }
        for (Map.Entry<String, String> entry : placeholders.entrySet()) {
            String key = "{" + entry.getKey() + "}";
            String value = entry.getValue() == null ? "" : entry.getValue();
            rendered = rendered.replace(key, value);
        }
        return rendered;
    }

    private List<String> tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuote = false;
        boolean inDoubleQuote = false;

        for (int i = 0; i < input.length(); i++) {
            char ch = input.charAt(i);
            if (ch == '"' && !inSingleQuote) {
                inDoubleQuote = !inDoubleQuote;
                continue;
            }
            if (ch == '\'' && !inDoubleQuote) {
                inSingleQuote = !inSingleQuote;
                continue;
            }
            if (Character.isWhitespace(ch) && !inSingleQuote && !inDoubleQuote) {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
                continue;
            }
            current.append(ch);
        }

        if (inSingleQuote || inDoubleQuote) {
            throw new IllegalArgumentException("agent command-template has unmatched quote");
        }
        if (current.length() > 0) {
            tokens.add(current.toString());
        }
        return tokens;
    }
}
