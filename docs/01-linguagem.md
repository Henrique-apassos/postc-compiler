# Linguagem PostC

Este documento descreve a linguagem **PostC**: o que você pode escrever, quais são as regras e como é um programa completo.

**PostC** é uma linguagem imperativa e estaticamente tipada que combina a estrutura de blocos e controle de fluxo da linguagem **C** com declarações pós-fixadas (`nome tipo`) e expressões em **Notação Polonesa Reversa (RPN)**, inspiradas em PostScript.

---

## 1. Estrutura de um Programa

Todo programa em PostC é composto por uma ou mais declarações de funções. A execução sempre começa pela função `main`, que retorna um inteiro (`int`):

```c
main int () {
    print("Ola, PostC!\n");
    return 0;
}
```

### Convenções Léxicas

* **Espaços em branco:** espaços, tabulações (`\t`) e quebras de linha são ignorados.
* **Comentários:**
  * Linha única: `// comentário`
  * Bloco: `/* comentário em várias linhas */`
* **Identificadores:** devem começar com letra (`a-z`, `A-Z`) ou sublinhado (`_`), seguidos de letras, dígitos ou sublinhados.
* **Palavras-chave reservadas:** `if`, `else`, `while`, `return`, `break`, `continue`, `int`, `float`, `bool`, `char`, `string`, `void`, `true`, `false`, `sqrt`, `neg`, `dup`, `swap`, `over`.

---

## 2. Tipos de Dados e Literais

### Tipos Base

| Tipo | Descrição | Exemplos de Literais |
| :--- | :--- | :--- |
| `int` | Inteiro de 64 bits com sinal | `0`, `42`, `-7` |
| `float` | Ponto flutuante de 64 bits (precisão dupla) | `3.14`, `-0.5`, `.25` |
| `bool` | Valor lógico | `true`, `false` |
| `char` | Caractere único entre aspas simples (aceita escapes) | `'a'`, `'\n'`, `'\''` |
| `string` | Cadeia de caracteres entre aspas duplas (aceita escapes) | `"PostC"`, `"linha 1\n"` |
| `void` | Ausência de valor (usado apenas como retorno de funções) | — |

### Vetores e Matrizes (`[]`)

Qualquer tipo base pode formar vetores ou matrizes multidimensionais adicionando `[]` ao tipo (`int[]`, `float[]`, `int[][]`).

Literais de vetor são escritos entre colchetes com expressões separadas por vírgula:

```c
v int[] = [1, 2, 3, 4];
notas float[] = [8.7, 7.5];
vazio int[] = [];
```

* O acesso a elementos usa índices baseados em zero: `v[0]`, `matriz[i][j]`.
* Os índices podem ser qualquer expressão RPN que resulte em `int`.

### Regras de Tipagem

* A linguagem é **estaticamente tipada**: toda variável, parâmetro e função deve declarar seu tipo explicitamente.
* Em operações aritméticas ou atribuições envolvendo `int` e `float`, o valor `int` é promovido automaticamente para `float`.
* Condições em `if` e `while` devem resultar em um valor booleano (`bool`).

---

## 3. Expressões em RPN (Notação Polonesa Reversa)

Em PostC, toda expressão é avaliada da esquerda para a direita usando uma **pilha de valores**:

1. **Operandos** (literais, variáveis, acessos a vetor ou chamadas de função) são empilhados.
2. **Operadores** desempilham os operandos necessários, executam a operação e empilham o resultado.
3. Ao final da expressão, deve restar exatamente **um valor** na pilha (exceto em chamadas de funções `void` usadas como comando isolado).

### Operadores

| Categoria | Operadores | Aridade | Exemplo em PostC | Equivalente Infixo |
| :--- | :--- | :---: | :--- | :--- |
| **Aritméticos** | `+`, `-`, `*`, `/`, `%`, `^` | 2 | `a b + 2 /` | `(a + b) / 2` |
| **Matemáticos Unitários** | `sqrt`, `neg` | 1 | `16 sqrt` | `sqrt(16)` |
| **Relacionais** | `<`, `<=`, `>`, `>=`, `==`, `!=` | 2 | `n 1 <=` | `n <= 1` |
| **Lógicos** | `&&`, `\|\|` | 2 | `x 0 > y 0 > &&` | `(x > 0) && (y > 0)` |
| **Negação lógica** | `!` | 1 | `trocou !` | `!trocou` |
| **Pilha** | `dup`, `swap`, `over`, `pop` | 1 / 2 / 2 / 1 | `x dup *` / `a b swap -` | `x * x` / `b - a` |

* **`neg`**: inverte o sinal do valor numérico (`int` ou `float`) no topo da pilha.
* **`dup`**: duplica o elemento no topo da pilha (`a` $\rightarrow$ `a a`).
* **`swap`**: inverte a posição dos dois elementos no topo da pilha. (`a b` $\rightarrow$ `b a`).
* **`over`**: copia o segundo elemento da pilha para o topo (`a b` $\rightarrow$ `a b a`).
* **`pop`**: descarta o elemento no topo da pilha (`a` $\rightarrow$ (vazio)), útil para ignorar valores intermediários ou retornos de funções mantendo seus efeitos colaterais.

### Agrupamento e Incremento/Decremento

* **Parênteses `( ... )`**: podem ser usados para agrupar subexpressões RPN e melhorar a legibilidade.
* **Pré e pós-incremento/decremento**: `++x`, `--x`, `x++`, `x--` funcionam em variáveis e elementos de vetor (`v[i]++`).

---

## 4. Variáveis, Atribuições e Funções

### Declaração de Variáveis

A declaração segue o formato `nome tipo` com inicialização opcional:

```c
contador int = 0;
media float;
ativo bool = true;
```

### Atribuição

```c
contador = contador 1 +;
media = 8.7 7.5 + 2 /;
v[0] = 10;
```

### Declaração de Funções

Funções seguem o formato `nome tipoRetorno (param1 tipo1, param2 tipo2) { ... }`:

```c
fibonacci int (n int) {
    if (n 1 <=) {
        return n;
    }
    return fibonacci(n 1 -) fibonacci(n 2 -) +;
}
```

* Funções com retorno diferente de `void` devem retornar um valor compatível com `return expr;`.
* Funções `void` podem encerrar com `return;` ou ao atingir o fim do bloco.

---

## 5. Estruturas de Controle

### Condicional (`if` / `else if` / `else`)

```c
if (nota 7.0 >=) {
    print("Aprovado\n");
} else if (nota 5.0 >=) {
    print("Recuperacao\n");
} else {
    print("Reprovado\n");
}
```

### Laço (`while`, `break`, `continue`)

```c
i int = 0;
while (i 10 <) {
    if (i 5 ==) {
        break;
    }
    print("%d ", i);
    i = i 1 +;
}
```

* `break;` encerra imediatamente o laço `while` mais interno.
* `continue;` pula o restante do corpo do laço e avança para a próxima verificação da condição.

---

## 6. Funções Nativas (*Built-ins*)

A linguagem disponibiliza funções nativas prontas para uso sem necessidade de importação:

| Função | Descrição | Exemplo |
| :--- | :--- | :--- |
| `print(valor)` | Imprime qualquer valor diretamente (incluindo vetores) | `print(vetor);` |
| `print(fmt, args...)` | Imprime texto formatado (`%d`, `%f`, `%s`, `%c`, `%b`, `%v`) | `print("Media: %f\n", m);` |
| `len(x)` | Retorna o tamanho (`int`) de um vetor ou de uma `string` | `n int = len(v);` |
| `abs(x)` | Retorna o valor absoluto de um `int` ou `float` | `d int = abs(a b -);` |
| `readInt()` | Lê um `int` da entrada padrão | `x int = readInt();` |
| `readFloat()` | Lê um `float` da entrada padrão | `y float = readFloat();` |
| `scan()` | Lê uma `string` da entrada padrão | `s string = scan();` |

---

## 7. Exemplo de Programa Completo

O programa abaixo calcula a média de notas armazenadas em um vetor e exibe o resultado formatado:

```c
// Calcula a media aritmetica dos elementos de um vetor de floats
calcularMedia float (notas float[], n int) {
    soma float = 0.0;
    i int = 0;

    while (i n <) {
        soma = soma notas[i] +;
        i = i 1 +;
    }

    return soma n /;
}

main int () {
    notas float[] = [8.7, 7.5, 9.0, 6.8];
    tamanho int = len(notas);
    media float = calcularMedia(notas, tamanho);

    print("Notas: %v\n", notas);
    print("Media final: %f\n", media);

    if (media 7.0 >=) {
        print("Situacao: Aprovado\n");
    } else {
        print("Situacao: Recuperacao\n");
    }

    return 0;
}
```