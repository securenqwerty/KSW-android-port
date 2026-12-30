#pragma once
#include <GLES3/gl3.h>

struct DeviceStats {
  GLint thermal = -1, battery = -1, systemInfo = -1;
  void cache(GLuint program) {
    thermal = glGetUniformLocation(program, "iThermal");
    battery = glGetUniformLocation(program, "iBattery");
    systemInfo = glGetUniformLocation(program, "iSystem");
  }
  void upload(const float *frame) const {
    if (thermal >= 0) glUniform4fv(thermal, 1, frame + 26);
    if (battery >= 0) glUniform4fv(battery, 1, frame + 30);
    if (systemInfo >= 0) glUniform4fv(systemInfo, 1, frame + 34);
  }
};
