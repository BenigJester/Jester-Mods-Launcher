#include "RootLaunchCommand.hpp"
#include <cassert>
#include <cstdio>

int main() {
    // Shell fixtures only: no game launch or injection.
    auto success = RootLaunchCommand::run("printf 'Starting: Intent'; exit 0");
    assert(success.exitCode == 0 && success.accepted());
    auto emptyFailure = RootLaunchCommand::run("exit 7");
    assert(emptyFailure.output.empty() && emptyFailure.exitCode == 7 && !emptyFailure.accepted());
    auto denied = RootLaunchCommand::run("printf 'SecurityException: private-token'; exit 0");
    assert(denied.exitCode == 0 && !denied.accepted());
    auto error = RootLaunchCommand::run("printf 'Error type 3'; exit 0");
    assert(!error.accepted());
    RootLaunchCommand::Result oversized;
    oversized.exitCode = 0;
    oversized.truncated = true;
    assert(!oversized.accepted());
    puts("PASS root launch command status and bounded failure classification");
}
