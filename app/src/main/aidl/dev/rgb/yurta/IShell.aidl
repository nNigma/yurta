package dev.rgb.yurta;

interface IShell {
    void destroy() = 16777114;
    /** Выполняет команду с правами shell, возвращает «код\nвывод». */
    String exec(in String[] args) = 1;
}
