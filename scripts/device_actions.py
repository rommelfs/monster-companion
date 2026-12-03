"""Serialize own native UI operations; never a lock on the motor or a safety stop."""
import threading
NATIVE_UI_LOCK=threading.Lock()
