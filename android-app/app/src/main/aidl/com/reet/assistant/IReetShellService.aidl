package com.reet.assistant;

interface IReetShellService {
    void destroy() = 16777114;
    String execCommand(String command) = 1;
}
