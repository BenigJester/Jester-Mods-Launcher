#pragma once
#include <algorithm>
#include <cctype>
#include <cstdio>
#include <string>
#include <sys/wait.h>

namespace RootLaunchCommand {
struct Result {
    std::string output;
    int exitCode = -1;
    bool truncated = false;
    bool accepted() const {
        if (exitCode != 0 || truncated) return false;
        auto text = output;
        std::transform(text.begin(), text.end(), text.begin(),
                       [](unsigned char c) { return static_cast<char>(std::tolower(c)); });
        for (const char *failure : {"error:", "error type", "does not exist", "exception occurred",
                                   "bad component name", "securityexception", "permission denial", "permission denied"})
            if (text.find(failure) != std::string::npos) return false;
        return true;
    }
};

// Bounded internal output; reports expose fixed categories and exit codes.
inline Result run(const std::string &command) {
    Result result;
    FILE *pipe = popen(command.c_str(), "r");
    if (!pipe) return result;
    char buffer[256];
    while (fgets(buffer, sizeof(buffer), pipe)) {
        const size_t room = 65536 - result.output.size();
        const std::string chunk(buffer);
        result.output.append(chunk, 0, room);
        if (chunk.size() > room) result.truncated = true;
    }
    const int status = pclose(pipe);
    if (status >= 0 && WIFEXITED(status)) result.exitCode = WEXITSTATUS(status);
    return result;
}
}
