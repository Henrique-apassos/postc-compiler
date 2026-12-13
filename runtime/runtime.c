#include <stdio.h>
#include <stdlib.h>
#include <stdint.h>
#include <string.h>

/*
Esse arquivo resolve problemas de Alto nível do PostC
- Alocação de arrays com metadado de tamanho
- %v para arrays
- Entrada do teclado
*/

// Aloca array de 'size' elementos de 8 bytes, guardando o tamanho em ptr[-1]
int64_t* postc_new_array(int64_t size){
    int64_t* raw = (int64_t*)calloc((size_t)(size + 1), sizeof(int64_t));
    if(!raw){
        fprintf(stderr, "Erro: falha ao alocar memoria \n");
        exit(1);
    }
    raw[0] = size;
    return raw + 1;
}

int64_t postc_len_array(int64_t* arr){
    return arr[-1];
}

int64_t postc_len_string(const char* s){
    return (int64_t)strlen(s);
}

void postc_print_int_array(int64_t* arr){
    int64_t n = arr[-1];
    printf("[");
    for(int i=0; i < n; i++){
        if(i > 0) printf(", ");
        printf("%ld", arr[i]);
    }
    printf("]");
}

void postc_print_float_array(double* arr){
    int64_t n = ((int64_t*)arr)[-1];
    printf("[");
    for(int i=0; i < n; i++){
        if(i > 0) printf(", ");
        printf("%g", arr[i]);
    }
    printf("]");
}

void postc_print_bool(int64_t b){
    printf("%s", b ? "true" : "false");
}

// Consome o restante da linha (incluindo o '\n') para evitar conflito com o próximo scan()
static void flush_line() {
    int c;
    while ((c = getchar()) != '\n' && c != EOF) {}
}

int64_t postc_read_int(){
    int64_t v = 0;
    scanf("%ld", &v);
    flush_line();
    return v;
}

double postc_read_float(){
    double v = 0.0;
    scanf("%lf", &v);
    flush_line();
    return v;
}

char* postc_scan(){
    char* buf = (char*)malloc(1024);
    if(!buf){
        fprintf(stderr, "Erro: falha ao alocar memoria \n");
        exit(1);
    }
    buf[0] = '\0';
    scanf("%1023[^\n]", buf);
    flush_line();
    
    return buf;
}