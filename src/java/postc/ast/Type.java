package postc.ast;

public enum Type {
    INT, FLOAT, CHAR, STRING, BOOL, VOID;

    public static Type fromString(String text){
        return switch (text) {
            case "int" -> INT;
            case "float" -> FLOAT;
            case "char" -> CHAR;
            case "string" -> STRING;
            case "bool" -> BOOL;
            case "void" -> VOID;
            default -> throw new IllegalArgumentException("Tipo desconhecido: " + text);
        };
    }
}

