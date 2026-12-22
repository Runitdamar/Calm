package com.runit.calm

import android.app.admin.DeviceAdminReceiver

// Asks for no powers. While active, Android will not uninstall Calm directly.
class AdminReceiver : DeviceAdminReceiver()
