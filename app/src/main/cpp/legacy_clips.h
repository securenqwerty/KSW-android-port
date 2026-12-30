#pragma once
#include <string>

// Compatibility only for older packages that omit one or more clip links.
// New scenes supply their graph through scene.frag.
namespace ksw3d::legacy {
template <class Find>
int next(const std::string &n, bool &inferredIdle, Find find) {
  int next = find(n + "_Loop");
  if (n == "Walk_Start")
    next = find("Walk_Loop");
  if (n == "WalkToRun" || n == "Evade_To_Run")
    next = find("Run_Loop");
  if (n == "Attack_Counter")
    next = find("Attack_Counter_End");
  if (n == "SwitchIn_Attack_Ex_Start")
    next = find("SwitchIn_Attack_Ex");
  if (next < 0)
    next = find(n + "_End");
  if (next < 0)
    next = find(n + " _End");
  if (next < 0 && n == "Attack_Special_02")
    next = find("Attack_Special_End");
  inferredIdle = next < 0;
  if (next < 0)
    next =
        find(n.rfind("MC_", 0) == 0 || n == "Gal_Special_End" ? "MC_Idle_Loop"
                                                              : "Idle_Loop");
  return next;
}

template <class Find> int entry(const std::string &n, Find find) {
  if (n.size() <= 5 || n.compare(n.size() - 5, 5, "_Loop"))
    return -1;
  auto stem = n.substr(0, n.size() - 5);
  int start = find(stem + "_Start");
  return start >= 0 ? start : find(stem);
}

template <class Find>
int exit(const std::string &n, float animTime, float duration, Find find) {
  if (n == "Attack_Special_01_Loop")
    return find("Attack_Special_End");
  if (n == "MC_Sprint_Loop")
    return find(animTime < duration * .5f ? "MC_Run_End_L" : "MC_Run_End_R");
  if (n.size() <= 5 || n.compare(n.size() - 5, 5, "_Loop"))
    return -1;
  return find(n.substr(0, n.size() - 5) + "_End");
}

template <class Find>
int via(const std::string &from, const std::string &to, Find find) {
  return from == "Walk_Loop" && to == "Run_Loop" ? find("WalkToRun") : -1;
}
template <class Clips> int ending(const Clips &clips, int next) {
  return next >= 0 && !clips[next].loop &&
                 clips[next].name.find("_End") != std::string::npos
             ? next
             : -1;
}
} // namespace ksw3d::legacy
